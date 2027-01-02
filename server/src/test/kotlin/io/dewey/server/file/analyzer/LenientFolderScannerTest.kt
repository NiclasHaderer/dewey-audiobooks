package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.BookName
import io.dewey.server.file.analyzer.impl.LenientFolderScanner
import kotlin.test.Test
import kotlin.test.assertEquals

class LenientFolderScannerTest {
    private fun assertNames(vararg expected: Pair<String, BookName>) =
        expected.forEach { (folder, name) ->
            assertEquals(name, LenientFolderScanner().readBookName(folder, inSeries = true), folder)
        }

    @Test
    fun `the position in a series can be written in many ways`() =
        assertNames(
            "1 - Title" to BookName("Title", position = 1f),
            "1. Title" to BookName("Title", position = 1f),
            "01 Title" to BookName("Title", position = 1f),
            "01-Title" to BookName("Title", position = 1f),
            "Book 1-Title" to BookName("Title", position = 1f),
            "2.5 - Title" to BookName("Title", position = 2.5f),
            "Vol 3: Title" to BookName("Title", position = 3f),
            "Vol. 4 Winter Tide" to BookName("Winter Tide", position = 4f),
            "Volume 5. Winter - Tide" to BookName("Winter - Tide", position = 5f),
            "Winter - Volume 6 - Tide" to BookName("Winter - Volume 6 - Tide", position = 6f),
            "Title Vol. 8" to BookName("Title Vol. 8", position = 8f),
            "Title, Book 9" to BookName("Title, Book 9", position = 9f),
            "Title (Book 9)" to BookName("Title (Book 9)", position = 9f),
            "Book 1 of 3 - Title" to BookName("Title", position = 1f),
            "Title - Book 1 of 3" to BookName("Title - Book 1 of 3", position = 1f),
            "Book 4" to BookName("Book 4", position = 4f),
        )

    @Test
    fun `a number that belongs to the title stays there`() {
        assertNames(
            "12 Rules for Life" to BookName("12 Rules for Life"),
            "3-Body Problem" to BookName("3-Body Problem"),
            "Catch - 22" to BookName("Catch - 22"),
            "1 - Catch - 22" to BookName("Catch - 22", position = 1f),
            "Catch - 22 - Book 1" to BookName("Catch - 22 - Book 1", position = 1f),
            "1. 12 Rules for Life" to BookName("12 Rules for Life", position = 1f),
            "11.22.63" to BookName("11.22.63"),
            "1984" to BookName("1984"),
            "3001 - The Final Odyssey" to BookName("3001 - The Final Odyssey"),
            "Title - Book 5 Rings" to BookName("Title - Book 5 Rings", position = 5f),
            "Title - 5 - Subtitle" to BookName("Title - 5 - Subtitle", position = 5f),
            "Title - Vol 4 (Unabridged)" to BookName("Title - Vol 4 (Unabridged)", position = 4f),
            "Book 1 & 2 - Title" to BookName("Book 1 & 2 - Title"),
            "#4 - Title" to BookName("Title", position = 4f),
            "Title - 1. Subtitle" to BookName("Title - 1. Subtitle", position = 1f),
            "(1994) - 1. Title (2003)" to BookName("Title", position = 1f, year = 2003),
            "Book 1 (Unabridged)" to BookName("Book 1 (Unabridged)", position = 1f),
            "Title - Book 1 of Mistborn" to BookName("Title - Book 1 of Mistborn"),
        )
    }

    @Test
    fun `a year, narrators and an ASIN are taken out of the title`() =
        assertNames(
            "1994 - Title" to BookName("Title", year = 1994),
            "(1994) - Title" to BookName("Title", year = 1994),
            "Title (1994)" to BookName("Title", year = 1994),
            "Title (1994) - Vol 2" to BookName("Title - Vol 2", position = 2f, year = 1994),
            "2 - Title (1994) {Ada Moss}" to
                BookName("Title", position = 2f, year = 1994, narrators = listOf("Ada Moss")),
            "Title - (1994)" to BookName("Title", year = 1994),
            "Vol 2 - (1994) - Title" to BookName("Title", position = 2f, year = 1994),
            "(1994) - Vol 2" to BookName("Vol 2", position = 2f, year = 1994),
            "Book 2 (1994)" to BookName("Book 2", position = 2f, year = 1994),
            "3. 1994 - Title" to BookName("Title", position = 3f, year = 1994),
            "1984 (1949) - Unabridged" to BookName("1984 - Unabridged", year = 1949),
            "2 - 1984 - A Novel (1949)" to BookName("1984 - A Novel", position = 2f, year = 1949),
            "1994 - Title (1994)" to BookName("Title", year = 1994),
            "1984 (1984)" to BookName("1984", year = 1984),
            "Title [B07XK4M2QD] (Unabridged)" to BookName("Title (Unabridged)", asin = "B07XK4M2QD"),
            "Title -" to BookName("Title"),
            "1994 - 1. Title" to BookName("Title", position = 1f, year = 1994),
            "1984 - Book 1" to BookName("1984 - Book 1", position = 1f),
            "1984 - Book 1 (1949)" to BookName("1984 - Book 1", position = 1f, year = 1949),
            "(1994)" to BookName("(1994)", year = 1994),
            "1949 - 1984" to BookName("1984", year = 1949),
            "1914-1918" to BookName("1914-1918"),
            "Title {Ada Moss & Ben Holt}" to BookName("Title", narrators = listOf("Ada Moss", "Ben Holt")),
            "Title[B07XK4M2QD]" to BookName("Title", asin = "B07XK4M2QD"),
            "2 \u2013 1994 \u2014 Title" to BookName("Title", position = 2f, year = 1994),
            "[B07XK4M2QD] - Title" to BookName("Title", asin = "B07XK4M2QD"),
            "Title [UNABRIDGED]" to BookName("Title [UNABRIDGED]"),
            "[B07XK4M2QD]" to BookName("[B07XK4M2QD]", asin = "B07XK4M2QD"),
            "Vol 4 - 1987 - Mort [B07XK4M2QD] {Ada Moss, Ben Holt}" to
                BookName("Mort", 4f, 1987, listOf("Ada Moss", "Ben Holt"), "B07XK4M2QD"),
        )

    @Test
    fun `a year in front stays when nothing else would tell two titles apart`() {
        val name = LenientFolderScanner().readBookName("1984 - Book 1 (1949)", inSeries = false)
        assertEquals(BookName("1984 - Book 1", year = 1949), name)
    }
}
