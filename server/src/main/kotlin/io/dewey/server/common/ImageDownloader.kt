package io.dewey.server.common

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Base64
import kotlin.time.Duration.Companion.minutes

private val DOWNLOAD_TIMEOUT = 1.minutes
private const val MAX_REDIRECTS = 5

/**
 * Fetches cover art from a URL which is untrusted input pointing at an unknown host
 * * may only reach public addresses
 * * may not read more than [MAX_IMAGE_BYTES].
 */
class ImageDownloader(
    private val client: HttpClient = imageClient(),
) {
    suspend fun download(source: String?): ByteArray? {
        if (source == null) return null
        val bytes = if (source.startsWith("data:")) {
            decodeDataUrl(source)
        } else {
            try {
                withTimeoutOrNull(DOWNLOAD_TIMEOUT) { fetch(source) }
                    ?: throw ErrorResponse.userError("Image URL did not answer in time")
            } catch (_: UnknownHostException) {
                throw ErrorResponse.userError("Image URL host has no public address")
            }
        }
        if (imageContentType(bytes) == null) {
            throw ErrorResponse.userError("Image is not a png, jpeg, gif, webp, avif or bmp")
        }
        return bytes
    }

    private fun decodeDataUrl(dataUrl: String): ByteArray {
        val separator = dataUrl.indexOf(',')
        if (separator < 0) throw ErrorResponse.userError("Image data URL has no payload")
        val header = dataUrl.substring(0, separator)
        if (!header.endsWith(";base64")) {
            throw ErrorResponse.userError("Only base64 encoded image data URLs are supported")
        }
        val payload = dataUrl.substring(separator + 1)
        // 4 base64 characters per 3 bytes, so this rejects oversized payloads before allocating them
        if (payload.length / 4L * 3L > MAX_IMAGE_BYTES) throw imageTooLarge()
        return try {
            Base64.getDecoder().decode(payload)
        } catch (_: IllegalArgumentException) {
            throw ErrorResponse.userError("Image data URL is not valid base64")
        }
    }

    private suspend fun fetch(rawUrl: String): ByteArray {
        var target = rawUrl
        repeat(MAX_REDIRECTS + 1) {
            when (val outcome = requestOnce(target)) {
                is Outcome.Body -> return outcome.bytes
                is Outcome.Redirect -> target = outcome.location
            }
        }
        throw ErrorResponse.userError("Image URL redirects too many times")
    }

    private suspend fun requestOnce(target: String): Outcome {
        val url = httpUrl(target)
        return client.prepareGet(url).execute { response ->
            val location = response.headers[HttpHeaders.Location]
            when {
                response.status.isRedirect() && location != null -> {
                    Outcome.Redirect(URLBuilder(url).takeFrom(location).buildString())
                }

                response.status != HttpStatusCode.OK -> {
                    throw ErrorResponse.userError("Image URL returned ${response.status.value}")
                }

                else -> {
                    val declared = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    if (declared != null && declared > MAX_IMAGE_BYTES) throw imageTooLarge()
                    Outcome.Body(response.bodyAsChannel().readCapped())
                }
            }
        }
    }

    private sealed interface Outcome {
        class Body(
            val bytes: ByteArray,
        ) : Outcome

        class Redirect(
            val location: String,
        ) : Outcome
    }
}

internal fun imageClient(resolve: (host: String) -> Array<InetAddress> = InetAddress::getAllByName) =
    HttpClient(OkHttp) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        engine {
            config {
                val publicDns =
                    object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            val addresses = resolve(hostname).toList()
                            if (addresses.any { it.isPrivate() }) throw UnknownHostException("$hostname is private")
                            return addresses
                        }
                    }
                dns(publicDns)
                // OkHttp does not look up a host that already is an address
                addInterceptor { chain ->
                    publicDns.lookup(chain.request().url.host)
                    chain.proceed(chain.request())
                }
            }
        }
    }

private fun HttpStatusCode.isRedirect(): Boolean = value in 301..308 && value != 304 && value != 305

// A Content-Length can lie or be absent, so the cap is enforced on what actually arrives
private suspend fun io.ktor.utils.io.ByteReadChannel.readCapped(): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = readAvailable(buffer)
        if (read <= 0) break
        if (out.size() + read > MAX_IMAGE_BYTES) throw imageTooLarge()
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private fun imageTooLarge() = ErrorResponse.userError("Image is larger than ${MAX_IMAGE_BYTES / (1024 * 1024)} MiB")

private fun httpUrl(target: String): String {
    // java.net.URI would reject special characters, the ktor parser does the parsing and normalises them
    val url =
        try {
            URLBuilder().takeFrom(target).apply { pathSegments = pathSegments }.build()
        } catch (_: Exception) {
            throw ErrorResponse.userError("Image URL is not a valid URL")
        }
    val scheme = url.protocol.name
    if (scheme != "http" && scheme != "https") {
        throw ErrorResponse.userError("Image URL must be http or https")
    }
    if (url.host.isEmpty()) throw ErrorResponse.userError("Image URL has no host")
    return url.toString()
}

private fun InetAddress.isPrivate(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return true
    }
    val bytes = address
    return when (bytes.size) {
        // 100.64.0.0/10 carrier grade NAT, and 0.0.0.0/8 "this network"
        4 -> (bytes[0].toInt() and 0xFF == 100 && (bytes[1].toInt() and 0xC0) == 64) || bytes[0].toInt() == 0

        // fc00::/7 unique local addresses, which isSiteLocalAddress does not cover
        16 -> (bytes[0].toInt() and 0xFE) == 0xFC

        else -> false
    }
}
