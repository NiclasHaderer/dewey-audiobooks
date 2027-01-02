package io.dewey.server.file.analyzer.impl

import io.dewey.server.common.extensions.relativeToBase
import io.dewey.server.file.analyzer.AudioFileAnalyzer
import io.dewey.server.file.analyzer.FileMetadata
import io.dewey.server.file.tagger.ReadonlyFileTagger
import kotlinx.datetime.LocalDate
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

/** What both folder scanners have in common. They only differ in how they read the name of a book's folder. */
abstract class BaseFolderScanner(
    override val name: String,
    override val label: String,
) : AudioFileAnalyzer {
    /** A number is only a position if the book is in the folder of a series. Otherwise it belongs to the title. */
    abstract fun readBookName(
        name: String,
        inSeries: Boolean,
    ): BookName

    override fun analyze(
        filePath: Path,
        tags: ReadonlyFileTagger,
        libraryPath: Path,
    ): FileMetadata? {
        val relativePath = filePath.relativeToBase(libraryPath) ?: return null
        val folders = folderNames(relativePath) ?: return null
        val book = readBookName(folders.book, inSeries = folders.series != null)
        // The files can repeat the title with or without the number that belongs to the folder
        val titles = listOf(book.title, readBookName(book.title, inSeries = true).title)
        val track = trackName(relativePath.nameWithoutExtension, folders.book, titles)
        return FileMetadata(
            title = track.title,
            trackNr = track.number,
            discNr = discNumber(filePath.parent.name) ?: discNumberInFileName(filePath.nameWithoutExtension),
            authors = folders.authors,
            book = book.title,
            series = folders.series,
            seriesIndex = book.position,
            date = book.year?.let { LocalDate(it, 1, 1) },
            narrators = book.narrators,
            asin = book.asin,
            cover = coverIn(filePath.parent),
        )
    }
}

/** What the name of the folder of a book says about it. */
data class BookName(
    val title: String,
    val position: Float? = null,
    val year: Int? = null,
    val narrators: List<String> = emptyList(),
    val asin: String? = null,
)

internal const val VOLUME = "(?:vol(?:ume)?\\.?|book)"
internal const val NUMBER = "(\\d{0,3}\\.\\d{1,2}|\\d{1,3})"

/** Follows a number that stands alone, unlike in "Book 1 & 2", "Book 1 and Book 2" and "Book 1 to 3". */
internal const val NO_SECOND_NUMBER = "(?! (?:&|\\+|and|to) (?:$VOLUME )?#?\\d)"

// A digit is required, or "[UNABRIDGED]" would be an ASIN
internal val ASIN = "\\[(?=[A-Z]*\\d)([A-Z0-9]{10})]".toRegex()
internal val NARRATORS = "\\{([^{}]*)}".toRegex()
internal const val YEAR = "(1\\d{3}|20\\d{2})"
internal val YEAR_IN_PARENTHESES = "\\($YEAR\\)".toRegex()

/**
 * The name without the last match of each of these, and what was in them. One that can hold others, like
 * "{Ada Moss (1987)}", has to come after them.
 */
internal fun takeOut(
    name: String,
    brackets: List<Regex>,
): Pair<String, List<String?>> {
    var rest = name
    val found =
        brackets.map { bracket ->
            val match = bracket.findAll(rest).lastOrNull() ?: return@map null
            rest = rest.removeRange(match.range)
            match.groupValues[1]
        }
    return rest to found
}
