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

/** What one part of a folder name like "Vol 3 - 1994 - Title" says about the book. */
private sealed interface NamePart {
    val text: String

    data class Title(
        override val text: String,
    ) : NamePart

    data class Year(
        override val text: String,
    ) : NamePart {
        val year = text.trim('(', ')').toInt()
    }

    data class Position(
        override val text: String,
        val number: Float,
        val behind: String,
    ) : NamePart
}

// A digit is required, or "[UNABRIDGED]" would be an ASIN
private val ASIN = "\\[(?=[A-Z]*\\d)([A-Z0-9]{10})]".toRegex()
private val NARRATORS = "\\{([^{}]*)}".toRegex()

private fun parseBookName(
    name: String,
    series: String?,
    authors: List<String>,
): FolderNames {
    val asin = ASIN.find(name)?.groupValues?.get(1)
    val narrators = NARRATORS
        .find(name)
        ?.groupValues
        ?.get(1)
        .orEmpty()
    val described = name.replaceFirst(ASIN, " ").replaceFirst(NARRATORS, " ")
    val parts = readParts(splitParts(described), inSeries = series != null)

    val position = parts.filterIsInstance<NamePart.Position>().firstOrNull()
    val title = parts.filterIsInstance<NamePart.Title>().joinToString(SEPARATOR) { it.text }
    // A book always has a title, so "Book 1 (1994)" is called "Book 1"
    val standIn = if (title.isEmpty()) position ?: parts.firstOrNull() else null
    return FolderNames(
        book = title.ifEmpty { standIn?.text ?: name },
        authors = authors,
        series = series,
        seriesIndex = position?.number.takeIf { series != null },
        year = parts.filterIsInstance<NamePart.Year>().find { it != standIn }?.year,
        narrators = parseNames(narrators),
        asin = asin,
    )
}

private val YEAR = "1\\d{3}|20\\d{2}".toRegex()
private val YEAR_IN_PARENTHESES = "\\((?:$YEAR)\\)".toRegex()

// "Title (1994)" has the year behind the title, and "1994-Title" has no spaces around the dash
private val YEAR_BEHIND = "(?: -)? ($YEAR_IN_PARENTHESES)(?= - | *$)".toRegex()
private val YEAR_IN_FRONT = "(^ | - )($YEAR|$YEAR_IN_PARENTHESES) ?- ?(?!\\d)".toRegex()

private fun splitParts(name: String): List<String> =
    // The spaces around it make a dash at either end a separator too
    " $name "
        .withPlainSpacing()
        .replace(YEAR_BEHIND, "$SEPARATOR$1")
        .replace(YEAR_IN_FRONT, "$1$2$SEPARATOR")
        .split(SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

private fun readParts(
    parts: List<String>,
    inSeries: Boolean,
): List<NamePart> {
    val sureYear = parts.find { YEAR_IN_PARENTHESES.matches(it) }
    val read = mutableListOf<NamePart>()
    val unread = ArrayDeque(parts)
    while (unread.isNotEmpty()) {
        val part = unread.removeFirst()
        val isInFront = read.none { it is NamePart.Title }
        // Without a series a number further back belongs to the title
        val canBePosition = (isInFront || inSeries) && read.none { it is NamePart.Position }
        val position = if (canBePosition) readPosition(part, isInFront) else null
        // The "1984" of "1984 - Book 1" and the "2001" of "2001 - A Space Odyssey (1968)" belong to the title
        val isYearBeforeTitle =
            isInFront && YEAR.matches(part) && read.none { it is NamePart.Year } && unread.any(::isTitle) &&
                (sureYear == null || sureYear == "($part)")
        val isYear = isYearBeforeTitle || YEAR_IN_PARENTHESES.matches(part)
        read += if (isYear) NamePart.Year(part) else position ?: NamePart.Title(part)
        if (position != null) unread.addAll(0, splitParts(position.behind))
    }
    return read
}

private fun isTitle(part: String) = !YEAR_IN_PARENTHESES.matches(part) && readPosition(part, isInFront = false) == null

private const val POSITION_LABEL = "(?:vol(?:ume)?\\.?|book)\\s*"
private const val NUMBER = "(\\d{0,3}\\.\\d{1,2}|\\d{1,3})(?: of \\d{1,3})?"

// What may follow a number, so "Book 1 of Mistborn" and "11.22.63" are not read as "Book 1" and "11.22"
private const val NUMBER_END = "(?:$|[.:-] ?(?!\\d)| (?!of ))"

private val LABELLED_NUMBER = "$POSITION_LABEL$NUMBER$NUMBER_END(.*)".toRegex(RegexOption.IGNORE_CASE)
private val PLAIN_NUMBER = "$NUMBER()".toRegex(RegexOption.IGNORE_CASE)

// "12. Rules for Life" and "01 Rules for Life" have a position, but "12 Rules for Life" and "3-Body Problem" are titles
private val MARKED_NUMBER = "$NUMBER(?:[.:]|-(?= )) ?(?!\\d)(.*)".toRegex(RegexOption.IGNORE_CASE)
private val ZERO_PADDED_NUMBER = "(?=0\\d)$NUMBER$NUMBER_END(.*)".toRegex(RegexOption.IGNORE_CASE)

private fun readPosition(
    part: String,
    isInFront: Boolean,
): NamePart.Position? {
    val forms =
        if (isInFront) {
            listOf(LABELLED_NUMBER, PLAIN_NUMBER, MARKED_NUMBER, ZERO_PADDED_NUMBER)
        } else {
            listOf(LABELLED_NUMBER)
        }
    val (number, behind) = forms.firstNotNullOfOrNull { it.matchEntire(part) }?.destructured ?: return null
    // "Title - Book 5 Rings" is all title
    if (!isInFront && behind.isNotBlank()) return null
    return NamePart.Position(part, number.toFloat(), behind.trim())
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
