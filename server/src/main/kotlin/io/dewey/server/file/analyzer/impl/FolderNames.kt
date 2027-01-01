package io.dewey.server.file.analyzer.impl

import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

data class FolderNames(
    val book: String,
    val authors: List<String>,
    val series: String? = null,
    val seriesIndex: Float? = null,
    val year: Int? = null,
    val narrators: List<String> = emptyList(),
    val asin: String? = null,
)

private val DISC = "(?<![a-z])(?:cd|dis[ck])[\\s_-]*(\\d{1,3})(?!\\d)".toRegex(RegexOption.IGNORE_CASE)

private val PART = "part[\\s_-]*(\\d{1,3})".toRegex(RegexOption.IGNORE_CASE)

/** The number of a folder like "CD 1", "Disc 02" or "Part 3" that holds a part of a book, or null for any other folder. */
fun discNumber(folder: String): Int? =
    // "Part 1 - The Gathering" can be a book
    (DISC.matchAt(folder, 0) ?: PART.matchEntire(folder))?.let { it.groupValues[1].toInt() }

/** The number of the disc in a file name like "Disc 1 - 01" or "Good Omens CD2 05". */
fun discNumberInFileName(name: String): Int? = DISC.find(name)?.let { it.groupValues[1].toInt() }

/** Reads `Author/Book/file` or `Author/Series/Book/file`, below any other folders. Null if there is no author. */
fun folderNames(relativePath: Path): FolderNames? {
    val folders = relativePath.map { it.name }.dropLast(1).dropLastWhile { discNumber(it) != null }
    if (folders.size < 2) return null
    val (author, series) =
        if (folders.size > 2) folders[folders.size - 3] to folders[folders.size - 2] else folders.first() to null
    return parseBookName(
        folders.last().withPlainSpacing(),
        series,
        parseNames(author).ifEmpty { listOf(author) },
    )
}

private const val SEPARATOR = " - "
private val LONG_DASH = " [\u2013\u2014] ".toRegex()
private val WHITESPACE = "\\s+".toRegex()

private fun String.withPlainSpacing() = replace(WHITESPACE, " ").replace(LONG_DASH, SEPARATOR)

data class TrackName(
    val title: String?,
    val number: Int?,
)

private val TRACK_NUMBER =
    "(\\d{1,3})(?: of \\d{1,3})?(?:$|[.:)_-] ?(?!\\d)| (?:[-_:] )?)(.*)".toRegex(RegexOption.IGNORE_CASE)

/** Reads names like "01", "01 - Title", "Book 01" and "Disc 1 - 01". */
fun trackName(
    relativePath: Path,
    book: String,
): TrackName {
    val name = relativePath.nameWithoutExtension.withPlainSpacing()
    val folder =
        relativePath
            .map { it.name.withPlainSpacing() }
            .dropLast(1)
            .last { discNumber(it) == null }
    // The number of "12 Rules for Life" belongs to the book and not to the file
    if (name.any { it.isLetter() } && book.contains(name, ignoreCase = true)) return TrackName(null, null)

    val prefix =
        listOf(folder, book).firstOrNull { it.length < name.length && name.startsWith(it, ignoreCase = true) }.orEmpty()
    val numbered = name.drop(prefix.length).trimSeparators()
    val withoutDisc = DISC.matchAt(numbered, 0)?.let { numbered.removeRange(it.range).trimSeparators() } ?: numbered
    val (number, title) = TRACK_NUMBER.matchEntire(withoutDisc)?.destructured ?: return TrackName(name, null)
    return TrackName(
        title = title.trim().ifEmpty { null },
        // An intro numbered 0 would be shown as track 0
        number = number.toInt().takeIf { it > 0 },
    )
}

private fun String.trimSeparators() = trimStart(' ', '-', '_', '.', ':', ',')

// A digit is required, or "[UNABRIDGED]" would be an ASIN
private val ASIN = "\\[(?=[A-Z]*\\d)([A-Z0-9]{10})]".toRegex()
private val NARRATORS = "\\{([^{}]*)}".toRegex()
private val YEAR = "1\\d{3}|20\\d{2}".toRegex()
private val YEAR_IN_PARENTHESES = "\\(($YEAR)\\)".toRegex()

// Two dashes can share the space between them, because "Vol 1 - (1994) - Title" loses its year
private val DASH = " -(?= )".toRegex()

/** Takes everything that is known out of a name like "Vol 3 - 1994 - Title [B07XK4M2QD]", so that the title is left. */
private fun parseBookName(
    name: String,
    series: String?,
    authors: List<String>,
): FolderNames {
    fun find(regex: Regex) = regex.find(name)?.groupValues?.get(1)

    val described =
        listOf(ASIN, NARRATORS, YEAR_IN_PARENTHESES)
            .fold(name) { rest, known -> rest.replaceFirst(known, " ") }
    // The spaces around it make a dash at either end a separator too
    val parts = " $described ".withPlainSpacing().split(DASH).map { it.trim() }.filter { it.isNotEmpty() }
    val (position, unnumbered) = takePosition(parts, inSeries = series != null)
    val sureYear = find(YEAR_IN_PARENTHESES)
    // The "2001" of "2001 - A Space Odyssey (1968)" belongs to the title
    val yearInFront = unnumbered.firstOrNull()?.takeIf { startsWithYear(unnumbered) && (sureYear ?: it) == it }
    return FolderNames(
        book =
            unnumbered
                .drop(if (yearInFront == null) 0 else 1)
                .joinToString(SEPARATOR)
                // "Book 1" has no other title
                .ifEmpty { parts.joinToString(SEPARATOR) }
                .ifEmpty { name },
        authors = authors,
        series = series,
        seriesIndex = position.takeIf { series != null },
        year = (sureYear ?: yearInFront)?.toInt(),
        narrators = parseNames(find(NARRATORS).orEmpty()),
        asin = find(ASIN),
    )
}

// "1984" alone is a title
private fun startsWithYear(parts: List<String>) = parts.size > 1 && YEAR.matches(parts.first())

/** The position in the series, and the parts without it. */
private fun takePosition(
    parts: List<String>,
    inSeries: Boolean,
): Pair<Float?, List<String>> {
    val front = if (startsWithYear(parts)) 1 else 0
    // Without a series "Title - Vol 1" and "Title - Vol 2" can only be told apart by their titles
    val candidates = if (inSeries) parts else parts.take(1)
    candidates.forEachIndexed { index, part ->
        val (number, behind) = readPosition(part, isInFront = index == front) ?: return@forEachIndexed
        return number to parts.take(index) + listOf(behind).filter { it.isNotEmpty() } + parts.drop(index + 1)
    }
    return null to parts
}

private const val POSITION_LABEL = "(?:vol(?:ume)?\\.?|book)\\s*"
private val POSITION =
    "($POSITION_LABEL)?(\\d{0,3}\\.\\d{1,2}|\\d{1,3})(?: of \\d{1,3})?(|[ .:-].*)".toRegex(RegexOption.IGNORE_CASE)

/** The number of a part like "Vol 3" or "3. Title", and the text behind it. */
private fun readPosition(
    part: String,
    isInFront: Boolean,
): Pair<Float, String>? {
    val (label, number, behind) = POSITION.matchEntire(part)?.destructured ?: return null
    val isLabelled = label.isNotEmpty()
    val isZeroPadded = number.length > 1 && number[0] == '0' && number[1].isDigit()
    val isMarked = behind.startsWith(".") || behind.startsWith(":") || behind.startsWith("- ")
    val text = behind.drop(1).trim()
    val isPosition =
        when {
            // "Book 1 of Mistborn"
            behind.startsWith(" of ", ignoreCase = true) -> false

            // "11.22.63"
            !behind.startsWith(" ") && behind.getOrNull(1) in '0'..'9' -> false

            text.isEmpty() && isLabelled -> true

            // "Title - Book 5 Rings" is all title
            !isInFront -> false

            // "12. Rules for Life" and "01 Rules for Life" have a position, "12 Rules for Life" and "3-Body Problem" do not
            else -> behind.isEmpty() || isLabelled || isMarked || isZeroPadded
        }
    return if (isPosition) number.toFloat() to text else null
}

private val NUMBERED_SERIES =
    "(.+?)(?:\\s*[,:-])?\\s+(?:$POSITION_LABEL#?|#)(\\d{1,3}(?:\\.\\d{1,2})?)".toRegex(RegexOption.IGNORE_CASE)

/** Splits the tag of a series like "Discworld #3" or "Discworld, Book 3". */
internal fun splitSeriesIndex(series: String): Pair<String, Float?> =
    NUMBERED_SERIES.matchEntire(series)?.destructured?.let { (name, index) -> name to index.toFloat() }
        ?: (series to null)

private val NAME_SEPARATOR = "[,&;]|\\s+and\\s+".toRegex(RegexOption.IGNORE_CASE)
private val COMMA_BEFORE_SUFFIX =
    ",\\s*(?=(?:Jr|Sr|II|III|IV|Ph\\.?\\s?D|M\\.?D)\\b)".toRegex(RegexOption.IGNORE_CASE)

/** Splits names like "Ada Moss, Ben Holt" and "Ada Moss & Ben Holt", but keeps "Ada Moss, Jr." together. */
internal fun parseNames(names: String): List<String> =
    names
        .replace(WHITESPACE, " ")
        .replace(COMMA_BEFORE_SUFFIX, " ")
        .split(NAME_SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
