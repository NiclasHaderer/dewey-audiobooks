package io.dewey.metadata

import io.dewey.server.common.OutboundHttpClient
import io.dewey.server.common.RequestFailed
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.fromHttpToGmtDate
import io.ktor.http.headers
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration as KotlinDuration

private const val MAX_LOGGED_BODY = 500
private const val MAX_METADATA_DOWNLOAD_BYTES = 16 * 1024 * 1024L
private const val CACHE_KEY_SEPARATOR = "--dewey--"

/**
 * A provider could not be reached or answered something unusable. Distinct from it not having the requested item.
 * With [retryAfter], the provider is left alone for that long, and the same request can work afterwards. It was not even
 * sent if the provider was already [paused].
 */
class MetadataProviderUnavailableException(
    message: String,
    cause: Throwable? = null,
    val retryAfter: KotlinDuration? = null,
    val paused: Boolean = false,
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
    private val http: OutboundHttpClient = OutboundHttpClient(),
) {
    private val throttle = throttle?.let { RequestThrottle(it) }
    private val cache = ResponseCache()

    private val backoffs = ConcurrentHashMap<String, Backoff>()
    private val log = logger {}

    val json = Json { ignoreUnknownKeys = true }

    /**
     * Returns null if the provider does not have the requested item or [parse] finds nothing, and throws if the request
     * itself failed.
     */
    suspend fun <T : Any> fetch(
        url: Url,
        extraHeaders: Headers = Headers.Empty,
        parse: (String) -> T?,
    ): T? = cache.getOrLoad(cacheKey(url, extraHeaders), parse) { request(url, extraHeaders) }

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
        val backoff = backoffs.computeIfAbsent(url.host) { Backoff() }
        backoff.ensureOpen(url)
        throttle?.awaitSlot()
        // The host can refuse another request while this one waits for its turn
        backoff.ensureOpen(url)
        val answer =
            try {
                val headers =
                    headers {
                        appendAll(defaultHeaders)
                        appendAll(extraHeaders)
                    }
                http.get(url, MAX_METADATA_DOWNLOAD_BYTES, headers, credentials)
            } catch (e: RequestFailed) {
                log.debug(e) { "$providerName request to $url failed" }
                // Any other failure is about this one answer, which would be the same next time
                val wait = if (e.cause is IOException) backoff.pause(url, "could not be reached") else null
                throw MetadataProviderUnavailableException(
                    "$providerName request to $url failed: ${e.message}",
                    e,
                    wait,
                )
            }

        if (answer.status.isRefusal()) {
            throw MetadataProviderUnavailableException(
                "$providerName request to $url returned ${answer.status}",
                retryAfter = backoff.pause(url, "answered ${answer.status}", answer.headers.retryAfter()),
            )
        }
        backoff.answered()

        if (answer.status == HttpStatusCode.NotFound) {
            log.debug { "$providerName has nothing at $url" }
            return null
        }
        if (!answer.status.isSuccess()) {
            log.debug {
                "$providerName request to $url returned ${answer.status}: ${answer.text().take(MAX_LOGGED_BODY)}"
            }
            throw MetadataProviderUnavailableException("$providerName request to $url returned ${answer.status}")
        }
        return answer.text()
    }

    private fun Backoff.ensureOpen(url: Url) {
        val wait = remaining() ?: return
        throw MetadataProviderUnavailableException(
            "$providerName is not answering right now, ${url.host} can be asked again in ${wait.inWholeSeconds + 1}s",
            retryAfter = wait,
            paused = true,
        )
    }

    private fun Backoff.pause(
        url: Url,
        reason: String,
        requested: KotlinDuration? = null,
    ): KotlinDuration =
        refused(requested).also { log.warn { "$providerName $reason, so ${url.host} gets no requests for $it" } }

    /** An answer which is not the expected JSON is a failure and not an empty result. */
    suspend inline fun <reified T : Any> getJson(url: Url): T? =
        fetch(url) { body ->
            try {
                json.decodeFromString<T>(body)
            } catch (e: SerializationException) {
                throw MetadataProviderUnavailableException(
                    "Could not deserialize the $providerName API response of $url",
                    e,
                )
            }
        }
}

private fun HttpStatusCode.isRefusal() =
    this == HttpStatusCode.TooManyRequests || this == HttpStatusCode.Forbidden || value >= 500

/** Either a number of seconds or a date. */
private fun Headers.retryAfter(): KotlinDuration? {
    val value = get(HttpHeaders.RetryAfter) ?: return null
    return value.toLongOrNull()?.seconds
        ?: runCatching { (value.fromHttpToGmtDate().timestamp - System.currentTimeMillis()).milliseconds }.getOrNull()
}

/** Starts requests in the order they arrive. */
internal class RequestThrottle(
    private val config: ThrottleConfig,
) {
    private val mutex = Mutex()
    private val startTimes = ArrayDeque<Long>()

    suspend fun awaitSlot() =
        mutex.withLock {
            if (startTimes.size == config.requests) {
                delay((startTimes.first() + config.window.toMillis() - System.currentTimeMillis()).milliseconds)
                startTimes.removeFirst()
            }
            startTimes.addLast(System.currentTimeMillis())
        }
}
