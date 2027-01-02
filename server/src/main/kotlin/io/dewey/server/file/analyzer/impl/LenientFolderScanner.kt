package io.dewey.server.file.analyzer.impl

private val YEAR_IN_FRONT = "\\(?$YEAR\\)? - (.*)".toRegex()

private const val POSITION_LABEL = "(?:$VOLUME\\s*#?|#)"
private const val POSITION_NUMBER = "$NUMBER(?: of \\d{1,3})?"

// The number can also follow a year, like in "1994 - 1. Title"
private val POSITIONS_IN_FRONT =
    listOf(
        // "Book 4 - Mort" and "04 Mort" are book 4, but "Book 1 of Mistborn" is a title
        "(?:$POSITION_LABEL|(?=0\\d))$POSITION_NUMBER$NO_SECOND_NUMBER(?: - |[.:-](?!\\d) ?| (?!of )|$)",
        // "4 - Mort" is book 4, but "12 Rules for Life" and "3-Body Problem" are titles
        "$POSITION_NUMBER$NO_SECOND_NUMBER(?: - |[.:](?!\\d) ?|- |$)",
    ).map { "(\\(?$YEAR\\)? - )?$it(.*)".toRegex(RegexOption.IGNORE_CASE) }

// "Mort - Book 4" is book 4, and "Catch - 22 - Book 1" is book 1 and not 22
private val POSITIONS_BEHIND =
    listOf(
        "(?<=[ (\\[])(?<! (?:&|\\+|and|to) )$POSITION_LABEL$POSITION_NUMBER(?=$|[)\\],:]| [-(\\[])",
        "(?<= - )$POSITION_LABEL$POSITION_NUMBER(?= (?!of )|\\.(?!\\d))",
        "(?<= - )$POSITION_NUMBER(?= - |\\. )",
    ).map { it.toRegex(RegexOption.IGNORE_CASE) }

private val ONLY_BRACKETS = "(?:\\([^()]*\\)|\\[[^\\[\\]]*]|\\s)*".toRegex()

private val DASH = " -(?= )".toRegex()

/** Reads folders that are named in many ways, and takes as much as it can out of them. */
class LenientFolderScanner : BaseFolderScanner("LenientFolderScanner", "Lenient folder scanner") {
    /** Reads names like "Vol 3 - 1994 - Title [B07XK4M2QD]". What is in front of the title is taken off it. */
    override fun readBookName(
        name: String,
        inSeries: Boolean,
    ): BookName {
        val (described, brackets) = takeOut(name, listOf(YEAR_IN_PARENTHESES, ASIN, NARRATORS))
        val (sureYear, asin, narrators) = brackets
        // What was taken out can leave a dash without a neighbor
        val fullTitle =
            " $described "
                .withPlainSpacing()
                .split(DASH)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(SEPARATOR)

        val front = POSITIONS_IN_FRONT.takeIf { inSeries }?.firstNotNullOfOrNull { it.matchEntire(fullTitle) }
        val (yearInFront, _, number, unnumbered) = front?.destructured?.toList() ?: listOf("", "", "", fullTitle)
        // The "2001" of "2001 - A Space Odyssey (1968)" belongs to the title
        val (year, rest) =
            YEAR_IN_FRONT
                .matchEntire(yearInFront + unnumbered)
                ?.destructured
                ?.toList()
                ?.takeIf { (year) -> sureYear == null || sureYear == year || yearInFront.isNotEmpty() }
                ?: listOf("", unnumbered)
        val behind = POSITIONS_BEHIND
            .takeIf { inSeries }
            ?.firstNotNullOfOrNull { it.find(rest) }
            ?.groupValues
            ?.get(1)
        val title = rest.takeUnless(ONLY_BRACKETS::matches)
        return BookName(
            // "Book 1", "Book 1 (Unabridged)" and "1984 - Book 1" have no other title
            title = title ?: fullTitle.ifEmpty { name },
            position = number.ifEmpty { behind.orEmpty() }.toFloatOrNull(),
            year = (sureYear ?: year.takeIf { title != null })?.toIntOrNull(),
            narrators = parseNames(narrators.orEmpty()),
            asin = asin,
        )
    }
}
