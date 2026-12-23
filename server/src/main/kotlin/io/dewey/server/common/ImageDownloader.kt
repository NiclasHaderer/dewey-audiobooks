package io.dewey.server.common

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.takeFrom
import java.io.IOException
import java.net.UnknownHostException
import java.util.Base64

private val log = logger {}

/**
 * Fetches cover art from a URL which is untrusted input pointing at an unknown host
 * * may only reach public addresses
 * * may not read more than [MAX_IMAGE_BYTES].
 */
class ImageDownloader {
    private val http = OutboundHttpClient()

    suspend fun download(source: String?): ByteArray? =
        try {
            load(source)
        } catch (e: RequestFailed) {
            throw e.asUserError()
        }

    private suspend fun load(source: String?): ByteArray? {
        if (source == null) return null
        val bytes = if (source.startsWith("data:")) {
            decodeDataUrl(source)
        } else {
            fetch(source)
        }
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
    suspend fun downloadOrNull(source: String?): ByteArray? {
        val failure =
            try {
                return load(source)
            } catch (e: ErrorResponse) {
                e
            } catch (e: RequestFailed) {
                if (e.cause is IOException && e.cause !is UnknownHostException) throw e.asUserError()
                e.asUserError()
            }
        log.warn { "Ignoring the cover at ${source?.take(200)}: ${failure.error}" }
        return null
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

    private suspend fun fetch(source: String): ByteArray {
        val answer = http.get(httpUrl(source), MAX_IMAGE_BYTES.toLong())
        if (answer.status != HttpStatusCode.OK) {
            throw ErrorResponse.userError("Image URL returned ${answer.status.value}")
        }
        return answer.bytes
    }
}

private fun RequestFailed.asUserError() = ErrorResponse.userError("Image URL $message")

private fun imageTooLarge() = ErrorResponse.userError("Image is larger than ${MAX_IMAGE_BYTES / (1024 * 1024)} MiB")

private fun httpUrl(target: String): Url {
    // java.net.URI would reject special characters, the ktor parser does the parsing and normalises them
    val url =
        try {
            URLBuilder().takeFrom(target).apply { pathSegments = pathSegments }.build()
        } catch (_: Exception) {
            throw ErrorResponse.userError("Image URL is not a valid URL")
        }
    if (url.host.isEmpty()) throw ErrorResponse.userError("Image URL has no host")
    return url
}
