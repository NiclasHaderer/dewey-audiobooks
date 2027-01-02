package io.dewey.server.file.analyzer.impl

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
