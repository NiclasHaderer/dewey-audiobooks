package io.dewey.server.common

import io.ktor.http.ContentType

const val MAX_IMAGE_BYTES = 16 * 1024 * 1024

fun imageContentType(bytes: ByteArray): ContentType? =
    when {
        // Any segment can follow the start marker, so only these three bytes are the same in every jpeg.
        bytes.startsWith("\u00FF\u00D8\u00FF") -> ContentType.Image.JPEG

        bytes.startsWith("\u0089PNG\r\n\u001A\n") -> ContentType.Image.PNG

        bytes.startsWith("GIF8") -> ContentType.Image.GIF

        bytes.startsWith("RIFF") && bytes.startsWith("WEBP", offset = 8) -> ContentType("image", "webp")

        bytes.startsWith("ftypavif", offset = 4) -> ContentType("image", "avif")

        bytes.startsWith("ftypavis", offset = 4) -> ContentType("image", "avif")

        bytes.startsWith("BM") -> ContentType("image", "bmp")

        else -> null
    }

private fun ByteArray.startsWith(
    magic: String,
    offset: Int = 0,
): Boolean = size >= offset + magic.length && magic.indices.all { this[offset + it] == magic[it].code.toByte() }
