package io.dewey.server.file.analyzer.impl

import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

data class TrackName(
    val title: String?,
    val number: Int?,
)

private val TRACK_NUMBER =
    "(\\d{1,3})(?: of \\d{1,3})?(?:$|[.:)_-] ?(?!\\d)| (?:[-_:] )?)(.*)".toRegex(RegexOption.IGNORE_CASE)

/** Reads names like "01", "01 - Title", "Book 01" and "Disc 1 - 01". */
fun trackName(
    file: String,
    folder: String,
    titles: List<String>,
): TrackName {
    val name = file.withPlainSpacing()
    // The number of "12 Rules for Life" belongs to the book and not to the file
    if (name.any { it.isLetter() } && titles.any { it.contains(name, ignoreCase = true) }) return TrackName(null, null)

    val prefix =
        (listOf(folder) + titles)
            .firstOrNull { it.length < name.length && name.startsWith(it, ignoreCase = true) }
            .orEmpty()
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
