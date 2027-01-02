package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.BookName
import io.dewey.server.file.analyzer.impl.FolderScanner
import io.dewey.server.file.analyzer.impl.LenientFolderScanner
import io.dewey.server.file.analyzer.impl.TagScanner
import io.dewey.server.file.scanner.hostileFlac
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.getPosixFilePermissions
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderScannerTest {
    @TempDir
    lateinit var folder: Path

    private val root by lazy { folder.toRealPath() }
    private val analyzers = AudioFileAnalyzers(listOf(TagScanner(), FolderScanner()))

    private fun analyze(
        path: String,
        vararg tags: String,
        scanners: List<String> = listOf("FolderScanner"),
    ): AudioFileAnalysisResult {
        val file = hostileFlac(root.resolve(path), tags.toList())
        return analyzers.forNames(scanners, combineFields = true).analyze(file, root)!!
    }

    private fun image(
        path: String,
        name: String,
    ) = byteArrayOf(-1, -40, -1).plus(name.toByteArray()).also { root.resolve(path).writeBytes(it) }

    private val tagsFirst = listOf("TagScanner", "FolderScanner")

    @Test
    fun `alone it does not use the tags`() {
        val result =
            analyze("Ada Moss/Tides/01 - Ebb.flac", "ARTIST=Ben Holt", "ALBUM=Other", "TITLE=Flow", "TRACKNUMBER=9")
        assertEquals(listOf("Ada Moss"), result.metadata.authors)
        assertEquals(
            listOf("Tides", "Ebb", 1),
            listOf(result.metadata.book, result.metadata.title, result.metadata.trackNr),
        )
    }

    @Test
    fun `the order decides whether the folders or the tags win`() {
        val tags = arrayOf("ARTIST=Ben Holt", "ALBUM=Other", "DESCRIPTION=Text")
        val folders = analyze("Ada Moss/Tides/1.flac", *tags, scanners = tagsFirst.reversed())
        assertEquals(
            listOf("Tides", listOf("Ada Moss"), "Text"),
            folders.run { listOf(metadata.book, metadata.authors, metadata.description) },
        )
        val tagged = analyze("Ada Moss/Tides/1.flac", *tags, scanners = tagsFirst)
        assertEquals(
            listOf("Other", listOf("Ben Holt"), "Text"),
            tagged.run { listOf(metadata.book, metadata.authors, metadata.description) },
        )
    }

    @Test
    fun `the disc is in the name of the folder or of the file`() {
        assertEquals(2, analyze("Ada Moss/Tides/CD 2/01.flac").metadata.discNr)
        assertEquals(3, analyze("Ada Moss/Tides/Disc 3 - 01.flac").metadata.discNr)
        assertNull(analyze("Ada Moss/Tides/01.flac").metadata.discNr)
    }

    @Test
    fun `a number belongs to the title without a series folder`() =
        listOf(FolderScanner(), LenientFolderScanner()).forEach {
            assertEquals(BookName("4 - Tides", year = 1987), it.readBookName("4 - Tides (1987)", inSeries = false))
        }

    @Test
    fun `files can repeat the title with or without the number of the folder`() =
        listOf("4 - Tides/Tides 03", "4 - Tides (1987)/4 - Tides 03").forEach {
            assertEquals(3, analyze("Ada Moss/$it.flac").metadata.trackNr, it)
        }

    private fun seriesOf(vararg tags: String) =
        analyze("Terry Pratchett/Discworld/4 - Mort/1.flac", *tags, scanners = tagsFirst)
            .let { it.metadata.series to it.metadata.seriesIndex }

    @Test
    fun `the series comes from the tags unless only the folder has a position`() {
        assertEquals("Discworld" to 4f, seriesOf())
        assertEquals("Discworld" to 4f, seriesOf("SERIES=discworld"))
        assertEquals("Discworld" to 4f, seriesOf("CATALOGNUMBER=1234"))
        assertEquals("Discworld" to 5f, seriesOf("SERIES=Discworld", "SERIES-PART=5"))
        assertEquals("Discworld" to 5f, seriesOf("SERIES-PART=5"))
        assertEquals("Discworld" to 4f, seriesOf("SERIES=Death"))
        assertEquals("Death" to 1f, seriesOf("SERIES=Death", "SERIES-PART=1"))
    }

    @Test
    fun `the cover is an image next to the files, or above the folder of a disc`() {
        val track = "Ada Moss/Tides/CD 1/1.flac"
        assertNull(analyze(track).metadata.cover)
        val above = image("Ada Moss/Tides/Folder.JPEG", "above")
        assertContentEquals(above, analyze(track).metadata.cover)
        image("Ada Moss/Tides/CD 1/back.jpg", "back")
        assertContentEquals(above, analyze(track).metadata.cover)
        val folderImage = image("Ada Moss/Tides/CD 1/folder.jpg", "folder")
        assertContentEquals(folderImage, analyze(track).metadata.cover)
        val cover = image("Ada Moss/Tides/CD 1/cover.png", "cover")
        assertContentEquals(cover, analyze(track).metadata.cover)
        val replaced = image("Ada Moss/Tides/CD 1/cover.png", "another cover")
        assertContentEquals(replaced, analyze(track).metadata.cover)
        assertNull(analyze("Ada Moss/Other/1.flac").metadata.cover)
    }

    @Test
    fun `a cover that is no image or a link is skipped`() {
        val track = "Ada Moss/Tides/1.flac"
        analyze(track)
        val cover = root.resolve("Ada Moss/Tides/cover.jpg")
        cover.writeText("no image")
        assertNull(analyze(track).metadata.cover)
        cover.deleteExisting()
        image("outside.jpg", "outside")
        cover.createSymbolicLinkPointingTo(root.resolve("outside.jpg"))
        assertNull(analyze(track).metadata.cover)
    }

    @Test
    fun `an unreadable cover neither stops the file nor the next cover`() {
        val track = "Ada Moss/Tides/1.flac"
        analyze(track)
        image("Ada Moss/Tides/cover.jpg", "cover")
        root.resolve("Ada Moss/Tides/cover.jpg").setPosixFilePermissions(emptySet())
        assertNull(analyze(track).metadata.cover)
        val next = image("Ada Moss/Tides/folder.jpg", "folder")
        assertContentEquals(next, analyze(track).metadata.cover)
    }

    @Test
    fun `a folder that cannot be listed does not stop the file`() {
        val track = "Ada Moss/Tides/1.flac"
        analyze(track)
        val book = root.resolve("Ada Moss/Tides")
        val permissions = book.getPosixFilePermissions()
        book.setPosixFilePermissions(permissions.filter { it != PosixFilePermission.OWNER_READ }.toSet())
        try {
            val result = analyzers.forNames(listOf("FolderScanner")).analyze(root.resolve(track), root)
            assertEquals("Tides" to null, result?.metadata?.book to result?.metadata?.cover)
        } finally {
            book.setPosixFilePermissions(permissions)
        }
    }

    @Test
    fun `a file name without a title leaves it to the tags`() {
        val foldersFirst = tagsFirst.reversed()
        assertEquals(
            "Ebb",
            analyze("Ada Moss/Tides/Tides 01.flac", "TITLE=Ebb", scanners = foldersFirst).metadata.title,
        )
        assertNull(analyze("Ada Moss/Tides/Tides 01.flac").metadata.title)
    }
}
