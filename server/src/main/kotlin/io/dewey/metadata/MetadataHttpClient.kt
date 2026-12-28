package io.dewey.metadata

import io.dewey.server.common.extensions.readAtMost
import io.dewey.server.common.outboundHttpClient
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.headers
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.authority
import io.ktor.http.charset
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.util.AttributeKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Duration
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_LOGGED_BODY = 500
private const val MAX_BODY_BYTES = 16 * 1024 * 1024L
private const val CACHE_KEY_SEPARATOR = "--dewey--"
private val ProviderAuthority = AttributeKey<String>("ProviderAuthority")

/** A provider could not be reached or answered something unusable. Distinct from it not having the requested item. */
class MetadataProviderUnavailableException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** At most [requests] requests are started within any [window]. */
data class ThrottleConfig(
    val requests: Int,
    val window: Duration,
)

internal class MetadataHttpClient(
    val providerName: String,
    throttle: ThrottleConfig? = null,
    private val defaultHeaders: Headers = Headers.Empty,
    private val credentials: Headers = Headers.Empty,
    client: HttpClient = outboundHttpClient(),
) {
    private val throttle = throttle?.let { RequestThrottle(it) }
    private val cache = ResponseCache()

    // Ktor drops only the Authorization header on its own when it follows a redirect
    private val credentialsOnlyForProvider =
        createClientPlugin("CredentialsOnlyForProvider") {
            on(SendingRequest) { request, _ ->
                if (request.url.authority != request.attributes[ProviderAuthority]) {
                    credentials.names().forEach(request.headers::remove)
                }
            }
        }

    private val client = client.config { install(credentialsOnlyForProvider) }
    private val log = logger {}

    val json = Json { ignoreUnknownKeys = true }

    /** Returns null if the provider does not have the requested item, and throws if the request itself failed. */
    suspend fun fetch(
        url: Url,
        extraHeaders: Headers = Headers.Empty,
    ): String? = cache.getOrLoad(cacheKey(url, extraHeaders)) { request(url, extraHeaders) }

    private fun cacheKey(
        url: Url,
        extraHeaders: Headers,
    ): String =
        if (extraHeaders.isEmpty()) {
            url.toString()
        } else {
            url.toString() + extraHeaders.entries().sortedBy { it.key }.joinToString(prefix = CACHE_KEY_SEPARATOR) {
                "${it.key}=${it.value.joinToString(",")}"
            }
        }

    private suspend fun request(
        url: Url,
        extraHeaders: Headers,
    ): String? {
        throttle?.awaitSlot()
        val (status, body) =
            try {
                client
                    .prepareGet(url) {
                        attributes[ProviderAuthority] = url.authority
                        headers {
                            appendAll(defaultHeaders)
                            appendAll(credentials)
                            appendAll(extraHeaders)
                        }
                    }.execute { it.status to it.readBody() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.debug(e) { "$providerName request to $url failed" }
                throw MetadataProviderUnavailableException("$providerName request to $url failed", e)
            }

        if (status == HttpStatusCode.NotFound) {
            log.debug { "$providerName has nothing at $url" }
            return null
        }
        if (!status.isSuccess()) {
            log.debug { "$providerName request to $url returned $status: ${body.take(MAX_LOGGED_BODY)}" }
            throw MetadataProviderUnavailableException("$providerName request to $url returned $status")
        }
        return body
    }

    private suspend fun HttpResponse.readBody(): String {
        val body =
            bodyAsChannel().readAtMost(MAX_BODY_BYTES, contentLength()) {
                IOException("The answer is larger than $MAX_BODY_BYTES bytes")
            }
        return body.toString(charset() ?: Charsets.UTF_8)
    }

    /** An answer which is not the expected JSON is a failure and not an empty result. */
    suspend inline fun <reified T> getJson(url: Url): T? {
        val body = fetch(url) ?: return null
        return try {
            json.decodeFromString<T>(body)
        } catch (e: SerializationException) {
            throw MetadataProviderUnavailableException(
                "Could not deserialize the $providerName API response of $url",
                e,
            )
        }
    }

    private class RequestThrottle(
        private val config: ThrottleConfig,
    ) {
        private val mutex = Mutex()
        private val startTimes = ArrayDeque<Long>()

        suspend fun awaitSlot() {
            while (true) {
                val waitFor =
                    mutex.withLock {
                        val now = System.currentTimeMillis()
                        while (startTimes.isNotEmpty() && now - startTimes.first() >= config.window.toMillis()) {
                            startTimes.removeFirst()
                        }
                        if (startTimes.size < config.requests) {
                            startTimes.addLast(now)
                            return
                        }
                        startTimes.first() + config.window.toMillis() - now
                    }
                delay(waitFor.milliseconds)
            }
        }
    }
}
