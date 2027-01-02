package io.dewey.server.file.analyzer.impl

private const val TITLE = "(?![- ])(.+)"

private val POSITIONS =
    listOf(
        // "Book 4 - Mort" is book 4, but "Book 1 of Mistborn" is a title
        "(?:$VOLUME ?#?|#)$NUMBER$NO_SECOND_NUMBER" +
            "(?: - |[.:-](?!\\d) ?| (?!of |[(\\[{]))$TITLE",
        // "4 - Mort" is book 4, but "12 Rules for Life" is a title
        "$NUMBER(?: - |\\. )$TITLE",
    ).map { it.toRegex(RegexOption.IGNORE_CASE) }

private fun behindTitle(bracket: Regex) = "(?<=.)(?: -)? ?$bracket".toRegex()

private val BRACKETS = listOf(YEAR_IN_PARENTHESES, ASIN, NARRATORS).map(::behindTitle)

/** Reads folders that are named in one fixed way, and takes everything it does not know for a part of the title. */
class FolderScanner : BaseFolderScanner("FolderScanner", "Folder scanner") {
    /**
     * Reads `Position - Title (Year) {Narrator} [ASIN]`, where only the title is required and the brackets can be in any
     * order. Everything else belongs to the title.
     */
    override fun readBookName(
        name: String,
        inSeries: Boolean,
    ): BookName {
        val (position, described) =
            POSITIONS
                .takeIf { inSeries }
                ?.firstNotNullOfOrNull { it.matchEntire(name) }
                ?.destructured
                ?.toList()
                ?: listOf("", name)
        val (title, brackets) = takeOut(described, BRACKETS)
        val (year, asin, narrators) = brackets
        return BookName(
            title = title,
            position = position.toFloatOrNull(),
            year = year?.toInt(),
            narrators = parseNames(narrators.orEmpty()),
            asin = asin,
        )
    }
}
