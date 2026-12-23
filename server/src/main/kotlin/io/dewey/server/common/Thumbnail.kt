package io.dewey.server.common

import io.dewey.models.ImagePreview
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream
import kotlin.io.encoding.Base64
import kotlin.math.max
import kotlin.math.roundToInt

// A cover tile is about 180 px wide, which a phone draws with up to 2.6 times as many pixels
private const val THUMBNAIL_SIZE = 480
private const val THUMBNAIL_QUALITY = 0.75f

// Drawn larger it is a blur
private const val BLUR_SIZE = 16
private const val BLUR_QUALITY = 0.4f

// A file of a few kilobytes can decode to gigabytes
private const val MAX_PIXELS = 50_000_000L

// The decoder keeps a large progressive jpeg in memory as a whole, outside of the heap. More of them at once can take
// more than a small server has.
private val decoding = Dispatchers.Default.limitedParallelism(2)

private val log = logger {}

/** Fits the image into a small jpeg. */
suspend fun thumbnail(image: ByteArray): ByteArray? =
    decode(image) { reader -> reader.readSmall(THUMBNAIL_SIZE).toJpeg(THUMBNAIL_QUALITY) }

suspend fun imagePreview(image: ByteArray): ImagePreview? =
    decode(image) { reader ->
        val blur = reader.readSmall(BLUR_SIZE).toJpeg(BLUR_QUALITY)
        ImagePreview(reader.getWidth(0), reader.getHeight(0), "data:image/jpeg;base64,${Base64.encode(blur)}")
    }

/** Null for an image that Java cannot decode, such as an avif, a CMYK jpeg or a broken file. */
private suspend fun <T> decode(
    image: ByteArray,
    block: (ImageReader) -> T,
): T? =
    withContext(decoding) {
        val input = MemoryCacheImageInputStream(image.inputStream())
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return@withContext null
        try {
            reader.input = input
            if (reader.getWidth(0).toLong() * reader.getHeight(0) > MAX_PIXELS) null else block(reader)
        } catch (e: Exception) {
            // The readers throw all kinds of unchecked exceptions for a broken file
            log.warn { "Could not decode an image: $e" }
            null
        } catch (e: OutOfMemoryError) {
            // A lossless webp is decoded at its full size, which a small heap has no room for
            log.warn { "Could not decode an image: $e" }
            null
        } finally {
            reader.dispose()
        }
    }

private fun ImageReader.readSmall(size: Int): BufferedImage {
    // Skipping pixels while reading saves most of the memory, and what is left is still enough to average over
    val step = max(1, max(getWidth(0), getHeight(0)) / max(size * 2, 256))
    var image = read(0, defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
    val scale = minOf(1.0, size.toDouble() / max(image.width, image.height))
    val width = max(1, (image.width * scale).roundToInt())
    val height = max(1, (image.height * scale).roundToInt())
    // Bilinear scaling looks at four pixels only, so anything below half the size would ignore some of them
    do {
        image = image.scaledTo(max(width, image.width / 2), max(height, image.height / 2))
    } while (image.width > width || image.height > height)
    return image
}

private fun BufferedImage.scaledTo(
    width: Int,
    height: Int,
): BufferedImage {
    val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = scaled.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    // A jpeg cannot be transparent
    graphics.drawImage(this, 0, 0, width, height, Color.WHITE, null)
    graphics.dispose()
    return scaled
}

private fun BufferedImage.toJpeg(quality: Float): ByteArray {
    val bytes = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    val param =
        writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality
        }
    MemoryCacheImageOutputStream(bytes).use { output ->
        writer.output = output
        writer.write(null, IIOImage(this, null, null), param)
    }
    writer.dispose()
    return bytes.toByteArray()
}
