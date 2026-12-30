package io.dewey.server.file.scanner

import io.dewey.models.FileScanner
import io.dewey.server.DeweyTest
import io.dewey.server.common.extensions.canonical
import io.dewey.server.copySettled
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.file.TrackManager
import io.dewey.server.newLibrary
import io.dewey.server.scanToEnd
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.mp.KoinPlatform.getKoin
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class LibraryScannerSymlinkTest : DeweyTest() {
    private val pipeline by lazy { getKoin().get<LibraryImportPipeline>() }

    private val sourceMp3: Path =
        generateSequence(Path.of("").toAbsolutePath()) { it.parent }
            .map { it.resolve("test-resources") }
            .first { it.isDirectory() }
            .resolve("Terry Pratchett/Good Omens/Good Omens.mp3")

    private fun book(
        parent: Path,
        author: String,
        title: String,
    ): Path {
        val folder = parent.resolve(author).resolve(title).also { it.createDirectories() }
        sourceMp3.copySettled(folder.resolve("$title.mp3"))
        return folder
    }

    private fun createLibrary(root: Path): Uuid =
        newLibrary(
            "lib",
            folders = listOf(root.absolutePathString()),
            fileScanners = listOf(FileScanner("AudioTagScanner"), FileScanner("AudioFolderScanner")),
        )

    private fun scan(id: Uuid) = pipeline.scanToEnd(id)

    private fun titles() = transaction { BookTable.selectAll().mapNotNull { it[BookTable.title] }.sorted() }

    @Test
    fun `a symlinked folder inside the library is not descended into`() {
        val root = dataDir.resolve("library").also { it.createDirectories() }
        val outside = dataDir.resolve("outside").also { it.createDirectories() }
        book(root, "Real Author", "Real Book")
        book(outside, "Linked Author", "Linked Book")
        Files.createSymbolicLink(root.resolve("Linked Author"), outside.resolve("Linked Author"))

        scan(createLibrary(root))

        assertEquals(listOf("Real Book"), titles())
    }

    @Test
    fun `a link to a folder already in the library does not import it twice`() {
        val root = dataDir.resolve("library").also { it.createDirectories() }
        book(root, "Real Author", "Real Book")
        Files.createSymbolicLink(root.resolve("Alias"), root.resolve("Real Author"))

        scan(createLibrary(root))

        assertEquals(listOf("Real Book"), titles())
        assertEquals(1L, transaction { TrackTable.selectAll().count() })
    }

    @Test
    fun `a link, or a file in a linked folder, is not read as a track`() {
        val outside = dataDir.resolve("outside").createDirectories().canonical()
        // Its tags name the author and the book, so it is a track wherever it lies
        val tagged = sourceMp3.resolveSibling("../../Derek Landy/The Demon Road/Demon Road.mp3").normalize()
        val target = outside.resolve("Demon Road.mp3").also { tagged.copySettled(it) }
        val library = getKoin().get<LibraryRoots>().of(createLibrary(dataDir.resolve("library").createDirectories()))!!
        val root = library.folders.single()
        val linkedFile = Files.createSymbolicLink(root.resolve("Linked Book.mp3"), target)
        val inLinkedFolder = Files.createSymbolicLink(root.resolve("Album"), outside).resolve(target.name)
        val trackManager = getKoin().get<TrackManager>()

        assertNotNull(trackManager.analyze(target, library.copy(folders = listOf(outside))))
        for (path in listOf(linkedFile, inLinkedFolder)) assertNull(trackManager.analyze(path, library), "$path")
    }

    @Test
    fun `a library whose root is a symlink is still scanned`() {
        val real = dataDir.resolve("real").also { it.createDirectories() }
        book(real, "Real Author", "Real Book")
        val link = Files.createSymbolicLink(dataDir.resolve("library"), real)

        scan(createLibrary(link))

        assertEquals(listOf("Real Book"), titles())
    }
}
