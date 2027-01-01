package io.dewey.server.file.analyzer

import io.dewey.server.file.tagger.ReadonlyFileTagger
import kotlinx.datetime.LocalDate
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AudioFileAnalyzersTest {
    private val testResources: Path =
        generateSequence(Path.of("").toAbsolutePath()) { it.parent }
            .map { it.resolve("test-resources") }
            .first { it.isDirectory() }

    private val file: Path =
        testResources
            .resolve("Terry Pratchett")
            .resolve("Good Omens")
            .resolve("Good Omens.mp3")

    private class StubAnalyzer(
        override val name: String,
        private val result: FileMetadata?,
    ) : AudioFileAnalyzer {
        var calls = 0
            private set

        override fun analyze(
            filePath: Path,
            tags: ReadonlyFileTagger,
            libraryPath: Path,
        ): FileMetadata? {
            calls++
            return result
        }
    }

    private fun result(
        book: String,
        series: String? = null,
        narrators: List<String> = emptyList(),
        description: String? = null,
        seriesIndex: Float? = null,
    ) = FileMetadata(
        title = "title",
        authors = listOf("author"),
        book = book,
        series = series,
        seriesIndex = seriesIndex,
        narrators = narrators,
        description = description,
    )

    private fun combined(vararg items: AudioFileAnalyzer) =
        analyzers(*items)
            .forNames(items.map { it.name }, combineFields = true)
            .analyze(file, testResources)

    private fun analyzers(vararg items: AudioFileAnalyzer) = AudioFileAnalyzers(items.toList())

    @Test
    fun `the requested order decides which analyzer wins`() {
        val tags = StubAnalyzer("tags", result("from tags"))
        val folders = StubAnalyzer("folders", result("from folders"))
        val registered = analyzers(tags, folders)

        assertEquals(
            "from folders",
            registered
                .forNames(listOf("folders", "tags"))
                .analyze(file, testResources)
                ?.metadata
                ?.book,
        )
        assertEquals(
            "from tags",
            registered
                .forNames(listOf("tags", "folders"))
                .analyze(file, testResources)
                ?.metadata
                ?.book,
        )
    }

    @Test
    fun `an unknown name is dropped`() {
        val tags = StubAnalyzer("tags", result("from tags"))

        val analyzed = analyzers(tags).forNames(listOf("nope", "tags")).analyze(file, testResources)

        assertEquals("from tags", analyzed?.metadata?.book)
    }

    @Test
    fun `without combining the first result is used whole`() {
        val tags = StubAnalyzer("tags", result("from tags"))
        val folders = StubAnalyzer("folders", result("from folders", series = "Discworld"))

        val analyzed =
            analyzers(tags, folders).forNames(listOf("tags", "folders")).analyze(file, testResources)

        assertNull(analyzed?.metadata?.series)
        assertEquals(0, folders.calls, "the lower priority analyzer must not even run")
    }

    @Test
    fun `combining fills the empty fields and leaves the others alone`() {
        val tags = StubAnalyzer("tags", result("from tags", description = "from tags"))
        val folders =
            StubAnalyzer(
                "folders",
                result("from folders", series = "Discworld", narrators = listOf("Stephen Briggs"), description = "no"),
            )

        val analyzed =
            analyzers(tags, folders)
                .forNames(listOf("tags", "folders"), combineFields = true)
                .analyze(file, testResources)

        assertEquals("from tags", analyzed?.metadata?.book, "the winner keeps the fields it filled")
        assertEquals("from tags", analyzed?.metadata?.description)
        assertEquals("Discworld", analyzed?.metadata?.series, "an empty field is taken from the next analyzer")
        assertEquals(listOf("Stephen Briggs"), analyzed?.metadata?.narrators)
    }

    @Test
    fun `combining walks past an analyzer without a result`() {
        val tags = StubAnalyzer("tags", null)
        val folders = StubAnalyzer("folders", result("from folders", series = "Discworld"))

        val analyzed =
            analyzers(tags, folders)
                .forNames(listOf("tags", "folders"), combineFields = true)
                .analyze(file, testResources)

        assertEquals("from folders", analyzed?.metadata?.book)
        assertEquals("Discworld", analyzed?.metadata?.series)
    }

    @Test
    fun `combining takes a series index only along with its series`() {
        val tags = StubAnalyzer("tags", result("b", series = "Discworld"))
        val folders = StubAnalyzer("folders", result("b", series = "Wrong", seriesIndex = 3f))
        val sameSeries = StubAnalyzer("same", result("b", series = "Discworld", seriesIndex = 4f))

        val mixed = combined(tags, folders)
        assertEquals("Discworld" to null, mixed?.metadata?.series to mixed?.metadata?.seriesIndex)
        val filled = combined(tags, sameSeries)
        assertEquals("Discworld" to 4f, filled?.metadata?.series to filled?.metadata?.seriesIndex)
    }

    @Test
    fun `combining keeps what an analyzer without a book found`() {
        val tags = StubAnalyzer("tags", FileMetadata(description = "from tags"))
        val folders = StubAnalyzer("folders", result("from folders"))

        assertEquals(
            "from folders" to "from tags",
            combined(tags, folders)?.let { it.metadata.book to it.metadata.description },
        )
        assertNull(combined(tags))
        val first = analyzers(tags, folders).forNames(listOf("tags", "folders")).analyze(file, testResources)
        assertEquals("from folders" to null, first?.let { it.metadata.book to it.metadata.description })
    }

    @Test
    fun `combining takes the full date of the year a folder names`() {
        val folders =
            StubAnalyzer("folders", FileMetadata(authors = listOf("a"), book = "b", date = LocalDate(1990, 1, 1)))
        val sameYear = StubAnalyzer("same", FileMetadata(date = LocalDate(1990, 5, 10)))
        val otherYear = StubAnalyzer("other", FileMetadata(date = LocalDate(2006, 5, 10)))

        assertEquals(LocalDate(1990, 5, 10), combined(folders, sameYear)?.metadata?.date)
        assertEquals(LocalDate(1990, 1, 1), combined(folders, otherYear)?.metadata?.date)
    }

    @Test
    fun `nothing to analyze with has no result`() {
        val analyzed = analyzers().forNames(listOf("tags")).analyze(file, testResources)

        assertNull(analyzed)
    }
}
