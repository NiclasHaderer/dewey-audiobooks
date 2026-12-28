package io.dewey.server.common

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.client.HttpClient
import io.ktor.client.plugins.SendCountExceedException
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.utils.io.readAvailable
import java.io.IOException
import java.net.UnknownHostException
import java.util.Base64

/**
 * Fetches cover art from a URL which is untrusted input pointing at an unknown host
 * * may only reach public addresses
 * * may not read more than [MAX_IMAGE_BYTES].
 */
class ImageDownloader(
    private val client: HttpClient = outboundHttpClient(),
) {
    suspend fun download(source: String?): ByteArray? {
        if (source == null) return null
        val bytes = if (source.startsWith("data:")) {
            decodeDataUrl(source)
        } else {
            try {
                fetch(source)
            } catch (_: UnknownHostException) {
                throw ErrorResponse.userError("Image URL host has no public address")
            } catch (_: SendCountExceedException) {
                throw ErrorResponse.userError("Image URL redirects too many times")
            } catch (_: IllegalArgumentException) {
                // OkHttp refuses any other scheme, also after a redirect
                throw ErrorResponse.userError("Image URL must be a valid http or https URL")
            } catch (_: IOException) {
                throw ErrorResponse.userError("Image URL could not be reached or did not answer in time")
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

    private suspend fun fetch(source: String): ByteArray =
        client.prepareGet(httpUrl(source)).execute { response ->
            if (response.status != HttpStatusCode.OK) {
                throw ErrorResponse.userError("Image URL returned ${response.status.value}")
            }
            val declared = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (declared != null && declared > MAX_IMAGE_BYTES) throw imageTooLarge()
            response.bodyAsChannel().readCapped()
        }
}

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
    if (url.host.isEmpty()) throw ErrorResponse.userError("Image URL has no host")
    return url.toString()
}
