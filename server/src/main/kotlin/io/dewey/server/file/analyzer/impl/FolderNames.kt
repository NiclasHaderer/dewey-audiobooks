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

/** The number of a folder like "CD 1" or "Disc 02" that holds a part of a book, or null for any other folder. */
fun discNumber(folder: String): Int? = DISC.matchAt(folder, 0)?.let { it.groupValues[1].toInt() }

/** The number of the disc in a file name like "Disc 1 - 01" or "Good Omens CD2 05". */
fun discNumberInFileName(name: String): Int? = DISC.find(name)?.let { it.groupValues[1].toInt() }

/** Reads `Author/Book/file` or `Author/Series/Book/file`, below any other folders. Null if there is no author. */
fun folderNames(relativePath: Path): FolderNames? {
    val folders = relativePath.map { it.name }.dropLast(1).dropLastWhile { discNumber(it) != null }
    if (folders.size < 2) return null
    val (author, series) =
        if (folders.size > 2) folders[folders.size - 3] to folders[folders.size - 2] else folders.first() to null
    return parseBookName(
        folders.last().replace(LONG_DASH, SEPARATOR),
        series,
        parseNames(author).ifEmpty { listOf(author) },
    )
}

data class TrackName(
    val title: String?,
    val number: Int?,
)

private val TRACK_NUMBER =
    (
        "[\\s_.:,-]*(?:${DISC.pattern}[\\s_.:,-]*)?" +
            "(?<number>\\d{1,3})(?:\\s+of\\s+\\d{1,3})?" +
            "(?:$|[.:)_]\\s*(?!\\d)|-(?!\\d)|\\s+(?:[-_:]\\s+)?)(?<title>.*)"
    ).toRegex(RegexOption.IGNORE_CASE)

/** Reads names like "01", "01 - Title", "Book 01" and "Disc 1 - 01". */
fun trackName(
    relativePath: Path,
    book: String,
): TrackName {
    val name = relativePath.nameWithoutExtension.replace(LONG_DASH, SEPARATOR)
    val folder =
        relativePath
            .map { it.name.replace(LONG_DASH, SEPARATOR) }
            .dropLast(1)
            .last { discNumber(it) == null }
    // The number of "12 Rules for Life" belongs to the book and not to the file
    if (name.any { it.isLetter() } && folder.contains(name, ignoreCase = true)) return TrackName(null, null)

    val prefix = listOf(folder, book).firstOrNull { name.startsWith(it, ignoreCase = true) }.orEmpty()
    val groups = TRACK_NUMBER.matchEntire(name.drop(prefix.length))?.groups ?: return TrackName(name, null)
    return TrackName(
        title = groups["title"]?.value?.trim()?.ifEmpty { null },
        // An intro numbered 0 would be shown as track 0
        number = groups["number"]!!.value.toInt().takeIf { it > 0 },
    )
}

// A digit is required, or "[UNABRIDGED]" would be an ASIN
private val ASIN = "\\s*\\[(?=[A-Z]*\\d)([A-Z0-9]{10})]".toRegex()
private val DANGLING_DASH = "^-\\s+|\\s+-$".toRegex()
private val NARRATORS = "(.+?)\\s*\\{([^{}]*)}".toRegex()
private const val POSITION_LABEL = "(?:vol(?:ume)?\\.?|book)\\s*"

// In "1984 - Book 1" the year is the title
private val YEAR =
    (
        "\\(?(1\\d{3}|20\\d{2})\\)?(?:\\s+-\\s*|-\\s+|-(?!\\d))" +
            "(?!\\s*$POSITION_LABEL[\\d.]+(?:\\s+of\\s+\\d+)?(?:\\s+\\(\\d{4}\\))?$)(.+)"
    ).toRegex(RegexOption.IGNORE_CASE)
private val YEAR_AT_END = "(.+?)(?:\\s+-)?\\s+\\((1\\d{3}|20\\d{2})\\)".toRegex()

private fun parseBookName(
    name: String,
    series: String?,
    authors: List<String>,
): FolderNames {
    val asin = ASIN.find(name)
    val withoutAsin = (if (asin != null) name.removeRange(asin.range) else name).trim().replace(DANGLING_DASH, "")
    val (withoutNarrators, narrators) =
        NARRATORS.matchEntire(withoutAsin)?.destructured?.let { (rest, names) -> rest to parseNames(names) }
            ?: (withoutAsin to emptyList())
    val (undated, outerYear) = splitYear(withoutNarrators)
    val (withoutPosition, position) = splitPosition(undated, series != null)
    // In "2 - 1994 - Title" the year only gets to the front once the position is gone
    val (title, year) = if (outerYear == null) splitYear(withoutPosition) else withoutPosition to outerYear
    return FolderNames(
        book = title.trim().ifEmpty { name },
        authors = authors,
        series = series,
        seriesIndex = position.takeIf { series != null },
        year = year,
        narrators = narrators,
        asin = asin?.groupValues?.get(1),
    )
}

private const val SEPARATOR = " - "
private val LONG_DASH = " [\u2013\u2014] ".toRegex()

private fun splitYear(name: String): Pair<String, Int?> {
    YEAR.matchEntire(name)?.destructured?.let { (year, title) -> return title to year.toInt() }
    YEAR_AT_END.matchEntire(name)?.destructured?.let { (title, year) -> return title to year.toInt() }
    return name to null
}

private val POSITION =
    (
        "(?<label>$POSITION_LABEL)?" +
            "(?<number>\\d{0,3}\\.\\d{1,2}|\\d{1,3})(?:\\s+of\\s+\\d{1,3})?(?!\\s+of\\s)" +
            "(?:$|(?<mark>[.:]|-(?=\\s))\\s*(?!\\d)|-(?!\\d)|\\s+)" +
            "(?<rest>.*)"
    ).toRegex(RegexOption.IGNORE_CASE)

private val LEADING_ZERO = "^0\\d".toRegex()

private fun splitPosition(
    name: String,
    inSeries: Boolean,
): Pair<String, Float?> {
    val parts = name.split(SEPARATOR)
    // Without a series only a number in front can be a position, one further back belongs to the title
    for ((index, part) in parts.withIndex().take(if (inSeries) parts.size else 1)) {
        val groups = POSITION.matchEntire(part.trim())?.groups ?: continue
        val rest = groups["rest"]?.value.orEmpty().trim()
        val number = groups["number"]!!.value
        // The numbers in "Catch - 22" and "Title - Book 5 Rings" are part of the title
        if (index > 0 && (groups["label"] == null || rest.isNotEmpty())) continue
        // "12 Rules for Life" and "3-Body Problem" are titles, "12. Rules for Life", "01 Rules for Life" and "Book 12 Rules for Life" are not
        val isMarked = groups["label"] != null || groups["mark"] != null || LEADING_ZERO.containsMatchIn(number)
        if (rest.isNotEmpty() && !isMarked) continue

        val remaining = parts.take(index) + listOf(rest).filter { it.isNotEmpty() } + parts.drop(index + 1)
        return remaining.joinToString(SEPARATOR).ifBlank { name } to number.toFloat()
    }
    return name to null
}

private val NUMBERED_SERIES =
    "(.+?)(?:\\s*[,:-])?\\s+(?:$POSITION_LABEL#?|#)(\\d{1,3}(?:\\.\\d{1,2})?)".toRegex(RegexOption.IGNORE_CASE)

/** Splits the tag of a series like "Discworld #3" or "Discworld, Book 3". */
internal fun splitSeriesIndex(series: String): Pair<String, Float?> =
    NUMBERED_SERIES.matchEntire(series)?.destructured?.let { (name, index) -> name to index.toFloat() }
        ?: (series to null)

private val WHITESPACE = "\\s+".toRegex()
private val NAME_GROUPS = "\\s*[&;]\\s*|\\s+and\\s+".toRegex(RegexOption.IGNORE_CASE)
private const val SUFFIX = "(?:Jr|Sr|II|III|IV|Ph\\.?\\s?D|M\\.?D)"
private val COMMA_BEFORE_SUFFIX = ",\\s*(?=$SUFFIX\\b)".toRegex(RegexOption.IGNORE_CASE)
private val NAME_SUFFIX = "\\s+$SUFFIX\\.?$".toRegex(RegexOption.IGNORE_CASE)
private val EAST_ASIAN = "[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]".toRegex()
private val SURNAME =
    "(?:(?:von|van|de|der|den|del|della|di|da|dos|du|la|le|al|el|bin|ibn) )*\\S+".toRegex(RegexOption.IGNORE_CASE)

/** Understands "Ada Moss, Ben Holt", "Moss, Ada" and "Moss, Ada & Holt, Ben", and returns "Ada Moss" for all. */
internal fun parseNames(names: String): List<String> =
    names
        .replace(WHITESPACE, " ")
        .replace(COMMA_BEFORE_SUFFIX, " ")
        .split(NAME_GROUPS)
        .flatMap { group ->
            val parts = group.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (isLastNameFirst(parts)) parts.chunked(2) { (last, first) -> firstNameFirst(last, first) } else parts
        }.distinct()

private fun isLastNameFirst(parts: List<String>): Boolean {
    if (parts.isEmpty() || parts.size % 2 != 0 || parts.first().contains(EAST_ASIAN)) return false
    val (last, first) = parts.map { it.replace(NAME_SUFFIX, "") }
    // One word is no full name, so in "Garcia Marquez, Gabriel" it has to be the first name
    return SURNAME.matches(last) || (parts.size == 2 && ' ' !in first)
}

private fun firstNameFirst(
    last: String,
    first: String,
): String {
    val suffix = NAME_SUFFIX.find(first)?.value.orEmpty()
    return "${first.removeSuffix(suffix)} $last$suffix"
}
