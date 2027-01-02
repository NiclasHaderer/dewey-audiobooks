package io.dewey.server.file.tagger

import io.dewey.server.file.analyzer.impl.VOLUME

private val NUMBERED_SERIES =
    "(.+?)(?:\\s*[,:-])?\\s+(?:$VOLUME\\s*#?|#)(\\d{1,3}(?:\\.\\d{1,2})?)"
        .toRegex(RegexOption.IGNORE_CASE)

/** Splits the tag of a series like "Discworld #3" or "Discworld, Book 3". */
internal fun splitSeriesIndex(series: String): Pair<String, Float?> =
    NUMBERED_SERIES.matchEntire(series)?.destructured?.let { (name, index) -> name to index.toFloat() }
        ?: (series to null)
