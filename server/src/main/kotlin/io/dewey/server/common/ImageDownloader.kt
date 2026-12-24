package io.dewey.server.common

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.utils.io.readAvailable
import java.net.InetAddress
import java.net.URI
import java.util.Base64

private val log = logger {}

private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
private const val MAX_REDIRECTS = 5

/**
 * Fetches cover art from a URL which is untrusted input pointing at an unknown host
 * * may only reach public addresses
 * * may not read more than [MAX_IMAGE_BYTES].
 */
class ImageDownloader(
    private val client: HttpClient =
        HttpClient {
            followRedirects = false
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 10_000
            }
        },
) {
    suspend fun download(source: String?): ByteArray? {
        if (source == null) return null
        val bytes = if (source.startsWith("data:")) decodeDataUrl(source) else fetch(source)
        if (imageContentType(bytes) == null) {
            throw ErrorResponse.userError("Image is not a png, jpeg, gif, webp, avif or bmp")
        }
        return bytes
    }

    /**
     * For a cover that comes along with other metadata, which is worth having without it. A connection that breaks or
     * times out is still thrown, because trying again later can help then. A host that does not resolve is not, because
     * it can be gone for good.
     */
    suspend fun downloadOrNull(source: String?): ByteArray? =
        try {
            download(source)
        } catch (e: ErrorResponse) {
            log.warn { "Ignoring the cover at ${source?.take(200)}: ${e.error}" }
            null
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
        var url = publicHttpUrl(URLBuilder(), rawUrl)
        repeat(MAX_REDIRECTS + 1) {
            when (val outcome = requestOnce(url)) {
                is Outcome.Body -> return outcome.bytes
                is Outcome.Redirect -> url = publicHttpUrl(URLBuilder(url), outcome.location)
            }
        }
        throw ErrorResponse.userError("Image URL redirects too many times")
    }

    private suspend fun requestOnce(url: String): Outcome =
        client.prepareGet(url).execute { response ->
            val location = response.headers[HttpHeaders.Location]
            when {
                response.status.isRedirect() && location != null -> {
                    Outcome.Redirect(location)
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

    private sealed interface Outcome {
        class Body(
            val bytes: ByteArray,
        ) : Outcome

        class Redirect(
            val location: String,
        ) : Outcome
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

// Rejects everything that is not an ordinary public http(s) endpoint
private fun publicHttpUrl(
    base: URLBuilder,
    target: String,
): String {
    // java.net.URI would reject special characters, the ktor parser does the parsing and normalises them in the path.
    // The client needs a URI with a host though, so whatever is still not one has to be rejected here.
    val url =
        try {
            base
                .takeFrom(target)
                .apply { pathSegments = pathSegments }
                .build()
                .also { requireNotNull(URI(it.toString()).host) }
        } catch (_: Exception) {
            throw ErrorResponse.userError("Image URL is not a valid URL")
        }
    val scheme = url.protocol.name
    if (scheme != "http" && scheme != "https") {
        throw ErrorResponse.userError("Image URL must be http or https")
    }
    val addresses =
        try {
            InetAddress.getAllByName(url.host)
        } catch (_: Exception) {
            throw ErrorResponse.userError("Image URL host cannot be resolved")
        }
    if (addresses.any { it.isPrivate() }) {
        throw ErrorResponse.userError("Image URL must point at a public address")
    }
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
