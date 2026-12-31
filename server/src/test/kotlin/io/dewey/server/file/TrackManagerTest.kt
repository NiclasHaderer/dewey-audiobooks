package io.dewey.server.file

import io.dewey.client.models.BookDetailed
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.SeriesDetailed
import io.dewey.models.FileScanner
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.access.getOrCreateImage
import io.dewey.server.database.tables.BookField
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.ImageTable
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.deweyServer
import io.dewey.server.file.analyzer.AudioFileAnalysisResult
import io.dewey.server.file.analyzer.FileMetadata
import io.dewey.server.file.scanner.LibraryRoots
import io.dewey.server.newLibrary
import io.dewey.server.pngBytes
import io.dewey.server.registerWithAccess
import io.ktor.http.Headers
import io.ktor.server.testing.ApplicationTestBuilder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.koin.mp.KoinPlatform.getKoin
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.fileSize
import kotlin.io.path.isDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

class TrackManagerTest : DeweyTest() {
    private val trackManager by lazy { getKoin().get<TrackManager>() }
    private val roots by lazy { getKoin().get<LibraryRoots>() }
    private var libId: Uuid = Uuid.random()

    private fun imported(block: suspend ApplicationTestBuilder.(Headers) -> Unit) =
        deweyServer { block(bearer(registerWithAccess("reader", libId, LibraryPermissionLevel.READONLY))) }

    private suspend fun ApplicationTestBuilder.theBook(token: Headers): BookDetailed {
        val listed = api
            .listBooks(libId, headers = token)
            .body()
            .items
            .single()
        return api.getBook(listed.id, libId, token).body()
    }

    private suspend fun ApplicationTestBuilder.theSeries(token: Headers): SeriesDetailed {
        val listed = api
            .listSeries(libId, headers = token)
            .body()
            .items
            .single()
        return api.getSeries(listed.id, libId, token).body()
    }

    private fun addPath(path: Path) {
        val library = roots.of(libId)!!
        trackManager.insert(trackManager.analyze(path, library)!!, libId)
    }

    private val testResources: Path =
        generateSequence(Path.of("").toAbsolutePath()) { it.parent }
            .map { it.resolve("test-resources") }
            .first { it.isDirectory() }

    // Dan Brown / Robert Langdon / 01 - Angels and Demons -> author + series + book
    private val bookWithSeries: Path =
        testResources
            .resolve("Dan Brown")
            .resolve("Robert Langdon")
            .toFile()
            .walkTopDown()
            .first { it.isFile && it.extension == "mp3" }
            .toPath()

    @BeforeTest
    fun createLibrary() {
        libId =
            newLibrary(
                "lib",
                folders = listOf(testResources.absolutePathString()),
                fileScanners = listOf(FileScanner("AudioTagScanner"), FileScanner("AudioFolderScanner")),
            )
    }

    @Test
    fun `adding a file links its book, author and series`() =
        imported { token ->
            addPath(bookWithSeries)

            val book = theBook(token)
            assertEquals(1, book.tracks.size, "the track must be imported")
            assertEquals(bookWithSeries.fileSize(), book.tracks.single().sizeBytes, "with the size of its file")
            assertEquals(listOf("Dan Brown"), book.authors.map { it.name }, "the book must be linked to its author")
            assertEquals(listOf("Robert Langdon"), book.series.map { it.title }, "and to its series")
        }

    @Test
    fun `a series dropped from the tags is dropped from the book`() =
        imported { token ->
            trackManager.insert(taggedWithSeries("Robert Langdon"), libId)
            assertEquals(
                listOf("Robert Langdon"),
                theBook(token).series.map { it.title },
                "sanity: the tags put the book in a series",
            )

            trackManager.insert(taggedWithSeries(null), libId)

            assertEquals(
                emptyList(),
                theBook(token).series.map { it.title },
                "retagging the file must unlink the series",
            )
        }

    @Test
    fun `a series lists its books by the index the tags gave them`() =
        imported { token ->
            fun volume(
                book: String,
                index: Float,
            ) = AudioFileAnalysisResult(
                title = book,
                book = book,
                metadata = FileMetadata(
                    authors = listOf("Dan Brown"),
                    book = book,
                    series = "Robert Langdon",
                    seriesIndex = index,
                ),
                durationMs = 60_000,
                path = "${bookWithSeries.absolutePathString()}.$book",
                lastModified = Instant.fromEpochMilliseconds(0),
                sizeBytes = 0,
            )
            trackManager.insert(volume("Angels and Demons", 2f), libId)
            trackManager.insert(volume("The Lost Symbol", 1.5f), libId)

            val books = theSeries(token).books
            assertEquals(listOf("The Lost Symbol", "Angels and Demons"), books.map { it.title })
            assertEquals(listOf(1.5f, 2f), books.map { it.series.single().index }, "each book carries its index")
        }

    @Test
    fun `genres from the tags land on the book and on its series`() =
        imported { token ->
            trackManager.insert(taggedWith("Fantasy", "Sci-Fi"), libId)

            assertEquals(setOf("Fantasy", "Sci-Fi"), theBook(token).genres.toSet())
            assertEquals(setOf("Fantasy", "Sci-Fi"), theSeries(token).genres.toSet())
        }

    @Test
    fun `a genre spelled differently by a second file is not duplicated`() =
        imported { token ->
            trackManager.insert(taggedWith("Fantasy"), libId)
            trackManager.insert(taggedWith("fantasy", "FANTASY"), libId)

            assertEquals(setOf("fantasy"), theBook(token).genres.toSet(), "the genre must be reused across spellings")
            assertEquals(
                setOf("fantasy"),
                theSeries(token).genres.toSet(),
                "a series shows the genres its books ended up with",
            )
        }

    private fun scanWithCover(
        cover: ByteArray,
        fileName: String = bookWithSeries.absolutePathString(),
    ) = AudioFileAnalysisResult(
        title = "Angels and Demons",
        book = "Angels and Demons",
        metadata = FileMetadata(
            authors = listOf("Dan Brown"),
            book = "Angels and Demons",
            series = "Robert Langdon",
            cover = cover,
        ),
        durationMs = 60_000,
        path = fileName,
        lastModified = Instant.fromEpochMilliseconds(0),
        sizeBytes = 0,
    )

    @Test
    fun `a rescan does not overwrite a cover that was edited`() =
        imported { token ->
            // TODO once we have a rescan endpoint use the API for this as well...
            trackManager.insert(scanWithCover(pngBytes(1, 2, 3)), libId)
            val bookId = theBook(token).id

            val edited = transaction { getOrCreateImage(pngBytes(9, 9, 9), null)!! }
            transaction {
                BookTable.update({ BookTable.id eq bookId }) {
                    it[coverId] = edited
                    it[locked] = setOf(BookField.COVER_ID)
                }
            }
            val images = transaction { ImageTable.selectAll().count() }

            trackManager.insert(scanWithCover(pngBytes(7, 7, 7)), libId)

            assertEquals(edited, theBook(token).cover?.id, "the file's embedded art must not replace an edited cover")
            assertEquals(images, transaction { ImageTable.selectAll().count() }, "and the skipped art is not stored")
        }

    @Test
    fun `tracks of one book with the same embedded art store one image`() {
        trackManager.insert(scanWithCover(pngBytes(1, 2, 3), "${bookWithSeries.absolutePathString()}.1"), libId)
        trackManager.insert(scanWithCover(pngBytes(1, 2, 3), "${bookWithSeries.absolutePathString()}.2"), libId)

        assertEquals(
            1L,
            transaction { ImageTable.selectAll().count() },
            "unchanged art must be recognised rather than stored again",
        )
    }

    @Test
    fun `art that changed on disk replaces the cover`() =
        imported { token ->
            trackManager.insert(scanWithCover(pngBytes(1, 2, 3)), libId)
            val first = theBook(token).cover?.id

            trackManager.insert(scanWithCover(pngBytes(4, 5, 6)), libId)

            assertNotEquals(first, theBook(token).cover?.id, "re-importing a file with new art must update the cover")
        }

    private fun taggedWithSeries(series: String?) =
        AudioFileAnalysisResult(
            title = "Angels and Demons",
            book = "Angels and Demons",
            metadata = FileMetadata(
                authors = listOf("Dan Brown"),
                book = "Angels and Demons",
                series = series,
            ),
            durationMs = 60_000,
            path = bookWithSeries.absolutePathString(),
            lastModified = Instant.fromEpochMilliseconds(0),
            sizeBytes = 0,
        )

    @Test
    fun `the publisher and the ISBN of the tags are kept out of locked fields`() =
        imported { token ->
            trackManager.insert(taggedWith(publisher = "Corgi", isbn = "9780552131063"), libId)
            val book = theBook(token)
            assertEquals("Corgi" to "9780552131063", book.publisher to book.isbn)

            transaction {
                BookTable.update({ BookTable.id eq book.id }) { it[locked] = setOf(BookField.PUBLISHER) }
            }
            trackManager.insert(taggedWith(publisher = "Other"), libId)
            assertEquals("Corgi", theBook(token).publisher)
        }

    // The test files carry no tags at all, so a scan result is handed to the importer directly
    private fun taggedWith(
        vararg genres: String,
        publisher: String? = null,
        isbn: String? = null,
    ) = AudioFileAnalysisResult(
        title = "Angels and Demons",
        book = "Angels and Demons",
        metadata = FileMetadata(
            authors = listOf("Dan Brown"),
            book = "Angels and Demons",
            series = "Robert Langdon",
            genres = genres.toList(),
            publisher = publisher,
            isbn = isbn,
        ),
        durationMs = 60_000,
        path = bookWithSeries.absolutePathString(),
        lastModified = Instant.fromEpochMilliseconds(0),
        sizeBytes = 0,
    )

    @Test
    fun `adding a second file of the same book reuses the author and series`() =
        imported { token ->
            addPath(bookWithSeries)
            val second =
                bookWithSeries.parent
                    .toFile()
                    .walkTopDown()
                    .first { it.isFile && it.extension == "mp3" && it.toPath() != bookWithSeries }
                    .toPath()

            addPath(second)

            assertEquals(2, theBook(token).tracks.size)
            assertEquals(
                1,
                api
                    .listAuthors(libId, headers = token)
                    .body()
                    .items.size,
                "the author is not duplicated",
            )
            assertEquals(
                1,
                api
                    .listSeries(libId, headers = token)
                    .body()
                    .items.size,
                "nor is the series",
            )
        }

    @Test
    fun `a file that moved to the folders of another library belongs to that library`() {
        addPath(bookWithSeries)
        val restricted = newLibrary("restricted", folders = listOf(testResources.absolutePathString()))
        trackManager.insert(trackManager.analyze(bookWithSeries, roots.of(restricted)!!)!!, restricted)

        assertEquals(restricted, transaction { TrackTable.selectAll().single()[TrackTable.library].value })
    }
}
