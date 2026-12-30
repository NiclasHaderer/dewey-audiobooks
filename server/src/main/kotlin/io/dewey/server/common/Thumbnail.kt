package io.dewey.server.common

import com.sun.management.OperatingSystemMXBean
import com.twelvemonkeys.imageio.metadata.jpeg.JPEG
import com.twelvemonkeys.imageio.metadata.jpeg.JPEGSegmentUtil
import com.twelvemonkeys.imageio.metadata.tiff.TIFF
import com.twelvemonkeys.imageio.metadata.tiff.TIFFReader
import io.dewey.models.ImagePreview
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.color.ColorSpace
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.lang.management.ManagementFactory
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

private const val GIBIBYTE = 1024L * 1024 * 1024

// The decoder keeps a large progressive jpeg in memory as a whole, outside of the heap, which takes up to 300 MB. Half of
// the cores stay free for everything else.
private val decoding =
    Dispatchers.Default.limitedParallelism(
        minOf(memoryBytes() / GIBIBYTE, Runtime.getRuntime().availableProcessors() / 2L).coerceAtLeast(2).toInt(),
    )

private val log = logger {}

// In a container this is the memory the container may use
private fun memoryBytes(): Long =
    (ManagementFactory.getOperatingSystemMXBean() as OperatingSystemMXBean).totalMemorySize

/** Fits the image into a small jpeg. */
suspend fun thumbnail(image: ByteArray): ByteArray? =
    decode(image) { reader ->
        reader.readSmall(THUMBNAIL_SIZE)?.upright(image.orientation())?.toJpeg(THUMBNAIL_QUALITY)
    }

suspend fun imagePreview(image: ByteArray): ImagePreview? =
    decode(image) { reader ->
        val orientation = image.orientation()
        reader.readSmall(BLUR_SIZE)?.upright(orientation)?.toJpeg(BLUR_QUALITY)?.let { blur ->
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            ImagePreview(
                width = if (orientation.swapsSides()) height else width,
                height = if (orientation.swapsSides()) width else height,
                blur = "data:image/jpeg;base64,${Base64.encode(blur)}",
            )
        }
    }

/** Null for an image that Java cannot decode correctly, such as an avif, a CMYK jpeg or a broken file. */
private suspend fun <T> decode(
    image: ByteArray,
    block: (ImageReader) -> T?,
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

private fun ImageReader.readSmall(size: Int): BufferedImage? {
    // Skipping pixels while reading saves most of the memory, and what is left is still enough to average over
    val step = max(1, max(getWidth(0), getHeight(0)) / max(size * 2, 256))
    var image = read(0, defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }).withPlainGray()
    // Java reads CMYK without an error, but converts it to pale colors
    if (image.colorModel.colorSpace.type == ColorSpace.TYPE_CMYK) return null
    val scale = minOf(1.0, size.toDouble() / max(image.width, image.height))
    val width = max(1, (image.width * scale).roundToInt())
    val height = max(1, (image.height * scale).roundToInt())
    // Bilinear scaling looks at four pixels only, so anything below half the size would ignore some of them
    do {
        image = image.scaledTo(max(width, image.width / 2), max(height, image.height / 2))
    } while (image.width > width || image.height > height)
    return image
}

// Java takes gray with transparency for linear light and would draw it too light. Gray without it is drawn correctly.
private fun BufferedImage.withPlainGray(): BufferedImage {
    if (raster.numBands != 2) return this
    val shift = colorModel.getComponentSize(0) - 8
    val plain = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val gray = raster.getSample(x, y, 0) shr shift
            val alpha = raster.getSample(x, y, 1) shr shift
            plain.setRGB(x, y, (alpha shl 24) or (gray shl 16) or (gray shl 8) or gray)
        }
    }
    return plain
}

/**
 * Phones store a photo the way the sensor saw it and note in its Exif data how to turn it. From 1 for upright to 8, the
 * way Exif counts them. Browsers follow it, but the small jpeg has no Exif data.
 */
private fun ByteArray.orientation(): Int =
    // Plenty of images have no Exif data or a broken one, and are still fine to show
    runCatching {
        val exif = JPEGSegmentUtil.readSegments(MemoryCacheImageInputStream(inputStream()), JPEG.APP1, "Exif").first()
        // A padding byte comes before the data
        val data = exif.data().apply { skip(1) }
        val entry = TIFFReader().read(MemoryCacheImageInputStream(data)).getEntryById(TIFF.TAG_ORIENTATION)
        (entry.value as Number).toInt().takeIf { it in 1..8 }
    }.getOrNull() ?: 1

private fun Int.swapsSides() = this >= 5

private fun BufferedImage.upright(orientation: Int): BufferedImage {
    val w = width.toDouble()
    val h = height.toDouble()
    val turn =
        when (orientation) {
            2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, w, 0.0)
            3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, w, h)
            4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h)
            5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)
            6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, h, 0.0)
            7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, h, w)
            8 -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w)
            else -> return this
        }
    val turned =
        if (orientation.swapsSides()) {
            BufferedImage(height, width, BufferedImage.TYPE_INT_RGB)
        } else {
            BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        }
    val graphics = turned.createGraphics()
    graphics.drawImage(this, turn, null)
    graphics.dispose()
    return turned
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
