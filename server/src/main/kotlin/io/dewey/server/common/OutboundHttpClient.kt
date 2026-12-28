package io.dewey.server.common

import io.dewey.server.common.extensions.readAtMost
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.SendCountExceedException
import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Headers
import io.ktor.http.HttpMessage
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLParserException
import io.ktor.http.Url
import io.ktor.http.authority
import io.ktor.http.charset
import io.ktor.http.contentLength
import io.ktor.util.AttributeKey
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/** The request got no complete answer. The message continues a sentence about the URL, like "redirects too many times". */
internal class RequestFailed(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal class Answer(
    val status: HttpStatusCode,
    override val headers: Headers,
    val bytes: ByteArray,
) : HttpMessage {
    fun text(): String = bytes.toString(runCatching { charset() }.getOrNull() ?: Charsets.UTF_8)
}

private class Credentials(
    val authority: String,
    val names: Set<String>,
)

private val CredentialsKey = AttributeKey<Credentials>("Credentials")

// Ktor drops only the Authorization header on its own when it follows a redirect
private val CredentialsStayWithHost =
    createClientPlugin("CredentialsStayWithHost") {
        on(SendingRequest) { request, _ ->
            val credentials = request.attributes[CredentialsKey]
            if (request.url.authority != credentials.authority) credentials.names.forEach(request.headers::remove)
        }
    }

internal class OutboundHttpClient(
    client: HttpClient = publicHttpClient(),
) {
    private val client = client.config { install(CredentialsStayWithHost) }

    /**
     * Throws [RequestFailed] unless there is a complete answer of at most [limit] bytes, whatever its status.
     * A redirect to another host does not get the [credentials].
     */
    suspend fun get(
        url: Url,
        limit: Long,
        headers: Headers = Headers.Empty,
        credentials: Headers = Headers.Empty,
    ): Answer =
        try {
            client
                .prepareGet(url) {
                    attributes[CredentialsKey] = Credentials(url.authority, credentials.names())
                    this.headers.appendAll(headers)
                    this.headers.appendAll(credentials)
                }.execute { response ->
                    val bytes =
                        response.bodyAsChannel().readAtMost(limit, response.contentLength()) {
                            RequestFailed("answered with more than ${limit / (1024 * 1024)} MiB")
                        }
                    Answer(response.status, response.headers, bytes)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RequestFailed) {
            throw e
        } catch (e: Exception) {
            // Ktor throws the cause of a cancellation, which can be any exception, instead of the cancellation itself
            currentCoroutineContext().ensureActive()
            throw RequestFailed(reason(e), e)
        }

    private fun reason(failure: Exception): String =
        when (failure) {
            is UnknownHostException -> "host has no public address"

            is SendCountExceedException -> "redirects too many times"

            is URLParserException -> "redirects to an invalid URL"

            // OkHttp refuses any other scheme, also after a redirect
            is IllegalArgumentException -> "must be a valid http or https URL"

            else -> "could not be reached or did not answer in time"
        }
}

/** Reaches only public addresses, also after a redirect, unless [dns] allows others. */
internal fun publicHttpClient(dns: Dns = PublicDns()) =
    HttpClient(OkHttp) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            // Some hosts answer a request they do not like by leaving the connection open without a body
            socketTimeoutMillis = 15_000
            requestTimeoutMillis = 30_000
        }
        engine {
            config {
                dns(dns)
                // OkHttp does not look up a host that already is an address
                addInterceptor { chain ->
                    dns.lookup(chain.request().url.host)
                    chain.proceed(chain.request())
                }
            }
        }
    }

internal class PublicDns(
    private val resolve: (host: String) -> List<InetAddress> = Dns.SYSTEM::lookup,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = resolve(hostname)
        if (addresses.any { it.isPrivate() }) throw UnknownHostException("$hostname is private")
        return addresses
    }
}

private val NAT64_PREFIX = InetAddress.getByName("64:ff9b::").address.copyOf(12)

// A NAT64 gateway connects 64:ff9b::a00:1 to 10.0.0.1. Public hosts without IPv6 get such addresses too, so the prefix
// alone says nothing.
private fun InetAddress.embeddedIpv4(): InetAddress? =
    address
        .takeIf { it.copyOf(12).contentEquals(NAT64_PREFIX) }
        ?.let { InetAddress.getByAddress(it.copyOfRange(12, 16)) }

private val LOCAL_NAT64_PREFIX = InetAddress.getByName("64:ff9b:1::").address.copyOf(6)
private val SIX_TO_FOUR_PREFIX = InetAddress.getByName("2002::").address.copyOf(2)

// Both can lead to a private IPv4 address, and no public host needs them: 64:ff9b:1::/48 is only for use inside a
// network, and 6to4 is deprecated
private fun InetAddress.isPrivateTranslation(): Boolean =
    listOf(LOCAL_NAT64_PREFIX, SIX_TO_FOUR_PREFIX).any { address.copyOf(it.size).contentEquals(it) }

private fun InetAddress.isPrivate(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return true
    }
    val bytes = address
    return when (bytes.size) {
        // 100.64.0.0/10 carrier grade NAT, and 0.0.0.0/8 "this network"
        4 -> (bytes[0].toInt() and 0xFF == 100 && (bytes[1].toInt() and 0xC0) == 64) || bytes[0].toInt() == 0

        // fc00::/7 unique local addresses, which isSiteLocalAddress does not cover
        16 -> (bytes[0].toInt() and 0xFE) == 0xFC || isPrivateTranslation() || embeddedIpv4()?.isPrivate() == true

        else -> false
    }
}
