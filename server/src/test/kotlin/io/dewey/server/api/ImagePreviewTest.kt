package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.common.imagePreview
import io.dewey.server.common.thumbnail
import io.dewey.server.copySettled
import io.dewey.server.database.access.getOrCreateImage
import io.dewey.server.database.access.keepAddingImagePreviews
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.ImagePreviewTable
import io.dewey.server.deweyServer
import io.dewey.server.file.scanner.LibraryImportPipeline
import io.dewey.server.jpegBytes
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.pngBytes
import io.dewey.server.registerWithAccess
import io.dewey.server.scanToEnd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.io.TempDir
import org.koin.mp.KoinPlatform.getKoin
import java.awt.Transparency
import java.awt.color.ColorSpace
import java.awt.image.BufferedImage
import java.awt.image.ComponentColorModel
import java.awt.image.DataBuffer
import java.awt.image.Raster
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageOutputStream
import kotlin.io.encoding.Base64
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ImagePreviewTest : DeweyTest() {
    @Test
    fun `books, series and authors carry the size and blur of their images`() =
        deweyServer {
            val libId = newLibrary("lib")
            val authorId = newAuthor("Frank Herbert", libId)
            val seriesId = newSeries("Dune", libId)
            val bookId = newBook("Dune", libId, authors = listOf(authorId), series = listOf(seriesId))
            val imageId = transaction { getOrCreateImage(jpegBytes(width = 300, height = 200), null)!! }
            transaction {
                BookTable.update({ BookTable.id eq bookId }) { it[coverId] = imageId }
                AuthorTable.update({ AuthorTable.id eq authorId }) { it[AuthorTable.imageId] = imageId }
            }
            whileAddingPreviews { awaitPreviews(1) }
            val token = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY))

            val preview = api.getBook(bookId, libId, token).body().coverPreview!!
            assertEquals(300 to 200, preview.width to preview.height)
            assertTrue(preview.blur.startsWith("data:image/jpeg;base64,"))
            assertTrue(
                preview.blur.length < 1200,
                "every list carries it, so it has to stay small: ${preview.blur.length}",
            )
            assertEquals(preview, api.getAuthor(authorId, libId, token).body().imagePreview)
            assertEquals(listOf(preview), api.getSeries(seriesId, libId, token).body().bookCoverPreviews)
        }

    @Test
    fun `analyzing the files again adds a missing preview`(
        @TempDir root: Path,
    ) {
        val fixture =
            generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .map { it.resolve("taglib/src/test/resources/pictures.mp3") }
                .first { it.exists() }
        fixture.copySettled(root.resolve("Author/Book").createDirectories().resolve("book.mp3"))
        val libId = newLibrary("lib", folders = listOf(root.toString()), metadataAgents = emptyList())
        val pipeline = getKoin().get<LibraryImportPipeline>()
        runBlocking {
            whileAddingPreviews {
                pipeline.scanToEnd(libId)
                awaitPreviews(1)
                transaction { ImagePreviewTable.deleteAll() }

                pipeline.scanToEnd(libId, reanalyze = true)
                awaitPreviews(1)
            }
        }
    }

    @Test
    fun `an image that cannot be decoded has no preview`() =
        runBlocking {
            assertNull(imagePreview(pngBytes(1, 2, 3)))
        }

    @Test
    fun `a photo is turned the way its exif data says`() {
        // Left half white, right half black. Turned clockwise, the white half is on top.
        val photo = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)
        photo.createGraphics().fillRect(0, 0, 100, 100)
        val turned = jpegBytes(photo).withOrientation(6)

        val preview = runBlocking { imagePreview(turned) }!!
        assertEquals(100 to 200, preview.width to preview.height)
        val small = ImageIO.read(runBlocking { thumbnail(turned) }!!.inputStream())
        assertEquals(100 to 200, small.width to small.height)
        assertTrue(small.red(50, 20) > 240, "the top has to be white")
        assertTrue(small.red(50, 180) < 15, "the bottom has to be black")
    }

    @Test
    fun `a transparent gray image keeps its tone`() {
        val gray = BufferedImage(GRAY_WITH_ALPHA, GRAY_WITH_ALPHA.createCompatibleWritableRaster(50, 50), false, null)
        for (y in 0 until 50) for (x in 0 until 50) gray.raster.setPixel(x, y, intArrayOf(100, 255))
        val png = ByteArrayOutputStream().also { ImageIO.write(gray, "png", it) }.toByteArray()

        val small = ImageIO.read(runBlocking { thumbnail(png) }!!.inputStream())
        assertTrue(small.red(25, 25) in 97..103, "100 turned into ${small.red(25, 25)}")
    }

    @Test
    fun `a CMYK jpeg has no preview`() {
        val raster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, 20, 20, 4, null)
        val bytes = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        MemoryCacheImageOutputStream(bytes).use {
            writer.output = it
            writer.write(null, IIOImage(raster, null, null), null)
        }

        assertNull(runBlocking { imagePreview(bytes.toByteArray()) })
    }

    @Test
    fun `a webp has a preview too`() {
        val webp =
            Base64.decode(
                "UklGRjwAAABXRUJQVlA4IDAAAADQAQCdASoDAAIAAgA0JaACdLoB+AADsAD+8MQL/yC5YXXI1/8gP+QH/ID/+PIAAAA=",
            )
        val preview = runBlocking { imagePreview(webp) }!!
        assertEquals(3 to 2, preview.width to preview.height)
    }

    private suspend fun whileAddingPreviews(block: suspend () -> Unit) =
        withContext(Dispatchers.IO) {
            val job = launch { keepAddingImagePreviews() }
            block()
            job.cancelAndJoin()
        }

    private suspend fun awaitPreviews(count: Long) =
        withTimeout(10.seconds) {
            while (transaction { ImagePreviewTable.selectAll().count() } < count) delay(10.milliseconds)
        }

    private fun BufferedImage.red(
        x: Int,
        y: Int,
    ): Int = getRGB(x, y) shr 16 and 0xFF

    // An Exif segment right after the start of the jpeg, with the orientation as its only entry
    private fun ByteArray.withOrientation(orientation: Byte): ByteArray {
        val tiff =
            byteArrayOf(
                0x4D,
                0x4D,
                0,
                42,
                0,
                0,
                0,
                8,
                0,
                1,
                1,
                0x12,
                0,
                3,
                0,
                0,
                0,
                1,
                0,
                orientation,
                0,
                0,
                0,
                0,
                0,
                0,
            )
        val exif = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (exif.size + 2).toByte()) + exif
        return copyOfRange(0, 2) + segment + copyOfRange(2, size)
    }

    private companion object {
        val GRAY_WITH_ALPHA =
            ComponentColorModel(
                ColorSpace.getInstance(ColorSpace.CS_GRAY),
                true,
                false,
                Transparency.TRANSLUCENT,
                DataBuffer.TYPE_BYTE,
            )
    }
}
