package io.dewey.server.file.analyzer.impl

import java.nio.file.Path
import kotlin.io.path.name

data class FolderNames(
    val book: String,
    val authors: List<String>,
    val series: String? = null,
)

internal val DISC = "(?<![a-z])(?:cd|dis[ck])[\\s_-]*(\\d{1,3})(?!\\d)".toRegex(RegexOption.IGNORE_CASE)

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
    return FolderNames(
        book = folders.last().withPlainSpacing().trim(),
        authors = parseNames(author).ifEmpty { listOf(author) },
        series = series,
    )
}

internal const val SEPARATOR = " - "
private val LONG_DASH = " [\u2013\u2014] ".toRegex()
internal val WHITESPACE = "\\s+".toRegex()

internal fun String.withPlainSpacing() = replace(WHITESPACE, " ").replace(LONG_DASH, SEPARATOR)
