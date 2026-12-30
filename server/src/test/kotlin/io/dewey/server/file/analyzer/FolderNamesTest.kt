package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.FolderNames
import io.dewey.server.file.analyzer.impl.discNumberInFileName
import io.dewey.server.file.analyzer.impl.folderNames
import io.dewey.server.file.analyzer.impl.parseNames
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderNamesTest {
    private fun assertFolders(vararg expected: Pair<String, FolderNames>) =
        expected.forEach { (path, names) -> assertEquals(names, folderNames(Path.of(path)), path) }

    private fun assertInSeries(vararg expected: Pair<String, FolderNames>) =
        expected.forEach { (folder, names) ->
            assertEquals(names, folderNames(Path.of("Author/Series/$folder/1.mp3")), folder)
        }

    private fun inSeries(
        book: String,
        seriesIndex: Float? = null,
        year: Int? = null,
        narrators: List<String> = emptyList(),
        asin: String? = null,
    ) = FolderNames(book, listOf("Author"), "Series", seriesIndex, year, narrators, asin)

    @Test
    fun `the last folders are the book, its series and its author`() =
        assertFolders(
            "Author/Book/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Series/Book/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
            "Fiction/English/Author/Series/Book/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
        )

    @Test
    fun `without an author folder there is nothing to read`() {
        assertNull(folderNames(Path.of("Book.m4b")))
        assertNull(folderNames(Path.of("Book/1.mp3")))
        assertNull(folderNames(Path.of("CD1/1.mp3")))
        assertNull(folderNames(Path.of("Book/CD1/1.mp3")))
    }

    @Test
    fun `a disc folder belongs to the book above it`() =
        assertFolders(
            "Author/Book/CD1/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Series/Book/Disc 02/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
            "Author/Book/disk 3/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/CD 1 of 2/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/Disc 1 - Dawn/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/CD Extras/1.mp3" to FolderNames("CD Extras", listOf("Author"), "Book"),
        )

    @Test
    fun `a file name can say which disc it is from`() =
        listOf(
            "Disc 1 - 01" to 1,
            "Good Omens CD2 05" to 2,
            "good_omens_disk_03_01" to 3,
            "01 - Chapter 2" to null,
            "ABCD 1" to null,
        ).forEach { (name, disc) -> assertEquals(disc, discNumberInFileName(name), name) }

    @Test
    fun `the position in a series can be written in many ways`() =
        assertInSeries(
            "1 - Title" to inSeries("Title", seriesIndex = 1f),
            "01 - Title" to inSeries("Title", seriesIndex = 1f),
            "1. Title" to inSeries("Title", seriesIndex = 1f),
            "01 Title" to inSeries("Title", seriesIndex = 1f),
            "01-Title" to inSeries("Title", seriesIndex = 1f),
            "Book 1-Title" to inSeries("Title", seriesIndex = 1f),
            "2.5 - Title" to inSeries("Title", seriesIndex = 2.5f),
            "214 - Title" to inSeries("Title", seriesIndex = 214f),
            "Book 7 - Title" to inSeries("Title", seriesIndex = 7f),
            "Vol 3 - Title" to inSeries("Title", seriesIndex = 3f),
            "Vol 3: Title" to inSeries("Title", seriesIndex = 3f),
            "Vol. 4 Winter Tide" to inSeries("Winter Tide", seriesIndex = 4f),
            "Volume 5. Winter - Tide" to inSeries("Winter - Tide", seriesIndex = 5f),
            "Winter - Volume 6 - Tide" to inSeries("Winter - Tide", seriesIndex = 6f),
            "Winter - Tide - Vol 8" to inSeries("Winter - Tide", seriesIndex = 8f),
            "Book 1 of 3 - Title" to inSeries("Title", seriesIndex = 1f),
            "Title - Book 1 of 3" to inSeries("Title", seriesIndex = 1f),
            "Book 4" to inSeries("Book 4", seriesIndex = 4f),
        )

    @Test
    fun `a number that belongs to the title stays there`() {
        assertInSeries(
            "12 Rules for Life" to inSeries("12 Rules for Life"),
            "3-Body Problem" to inSeries("3-Body Problem"),
            "Catch - 22" to inSeries("Catch - 22"),
            "1 - Catch - 22" to inSeries("Catch - 22", seriesIndex = 1f),
            "Catch - 22 - Book 1" to inSeries("Catch - 22", seriesIndex = 1f),
            "1. 12 Rules for Life" to inSeries("12 Rules for Life", seriesIndex = 1f),
            "11.22.63" to inSeries("11.22.63"),
            "1984" to inSeries("1984"),
            "3001 - The Final Odyssey" to inSeries("3001 - The Final Odyssey"),
            "Title - Book 5 Rings" to inSeries("Title - Book 5 Rings"),
            "Title - Book 1 of Mistborn" to inSeries("Title - Book 1 of Mistborn"),
        )
        assertFolders(
            "Author/12 Rules for Life/1.mp3" to FolderNames("12 Rules for Life", listOf("Author")),
            "Author/Apollo - 13/1.mp3" to FolderNames("Apollo - 13", listOf("Author")),
            "Author/01 - Title/1.mp3" to FolderNames("Title", listOf("Author")),
        )
    }

    @Test
    fun `a year, narrators and an ASIN are taken out of the title`() =
        assertInSeries(
            "1994 - Title" to inSeries("Title", year = 1994),
            "(1994) - Title" to inSeries("Title", year = 1994),
            "Title (1994)" to inSeries("Title", year = 1994),
            "Title (1994) - Vol 2" to inSeries("Title", seriesIndex = 2f, year = 1994),
            "2 - Title (1994) {Ada Moss}" to
                inSeries("Title", seriesIndex = 2f, year = 1994, narrators = listOf("Ada Moss")),
            "Title - (1994)" to inSeries("Title", year = 1994),
            "Title - Vol 2 (1994)" to inSeries("Title", seriesIndex = 2f, year = 1994),
            "Book 2 (1994)" to inSeries("Book 2", seriesIndex = 2f, year = 1994),
            "2 - 1994 - Title" to inSeries("Title", seriesIndex = 2f, year = 1994),
            "1994 - 1. Title" to inSeries("Title", seriesIndex = 1f, year = 1994),
            "1994 - 01 Title" to inSeries("Title", seriesIndex = 1f, year = 1994),
            "1984 - Book 1" to inSeries("1984", seriesIndex = 1f),
            "1984 - Book 1 (1949)" to inSeries("1984", seriesIndex = 1f, year = 1949),
            "(1994)" to inSeries("(1994)"),
            "1949 - 1984" to inSeries("1984", year = 1949),
            "1914-1918" to inSeries("1914-1918"),
            "1994 - 1 - Title" to inSeries("Title", seriesIndex = 1f, year = 1994),
            "1994 - Book 1 - Title" to inSeries("Title", seriesIndex = 1f, year = 1994),
            "Title {Ada Moss}" to inSeries("Title", narrators = listOf("Ada Moss")),
            "Title {Moss, Ada & Holt, Ben}" to inSeries("Title", narrators = listOf("Ada Moss", "Ben Holt")),
            "Title [B07XK4M2QD]" to inSeries("Title", asin = "B07XK4M2QD"),
            "Title[B07XK4M2QD]" to inSeries("Title", asin = "B07XK4M2QD"),
            "2 \u2013 1994 \u2014 Title" to inSeries("Title", seriesIndex = 2f, year = 1994),
            "Title - [B07XK4M2QD]" to inSeries("Title", asin = "B07XK4M2QD"),
            "[B07XK4M2QD] - Title" to inSeries("Title", asin = "B07XK4M2QD"),
            "Title [UNABRIDGED]" to inSeries("Title [UNABRIDGED]"),
            "[B07XK4M2QD]" to inSeries("[B07XK4M2QD]", asin = "B07XK4M2QD"),
            "Vol 3 - 1987 - Winter - Tide [B07XK4M2QD] {Ada Moss}" to
                inSeries(
                    "Winter - Tide",
                    seriesIndex = 3f,
                    year = 1987,
                    narrators = listOf("Ada Moss"),
                    asin = "B07XK4M2QD",
                ),
        )

    @Test
    fun `several names are told apart, whichever name comes first`() =
        listOf(
            "Terry Pratchett" to listOf("Terry Pratchett"),
            "Terry Pratchett, Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett & Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett and Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett; Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Ann Leckie, Bo Li & Cy Orr" to listOf("Ann Leckie", "Bo Li", "Cy Orr"),
            "Pratchett, Terry" to listOf("Terry Pratchett"),
            "Pratchett, Terry, Gaiman, Neil" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Pratchett, Terry & Gaiman, Neil" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Le Guin, Ursula K." to listOf("Ursula K. Le Guin"),
            "Garcia Marquez, Gabriel" to listOf("Gabriel Garcia Marquez"),
            "Kurt Vonnegut, Jr." to listOf("Kurt Vonnegut Jr."),
            "Vonnegut, Kurt, Jr." to listOf("Kurt Vonnegut Jr."),
            "Vonnegut, Jr., Kurt" to listOf("Kurt Vonnegut Jr."),
            "King, Martin Luther, Jr." to listOf("Martin Luther King Jr."),
            "Brandon Sanderson" to listOf("Brandon Sanderson"),
            "Ada   Moss" to listOf("Ada Moss"),
            "Peter Attia, MD, Bill Gifford" to listOf("Peter Attia MD", "Bill Gifford"),
            "Matthew Walker, PhD" to listOf("Matthew Walker PhD"),
            "John Gottman, Ph.D., Nan Silver" to listOf("John Gottman Ph.D.", "Nan Silver"),
            "\u6751\u4e0a\u6625\u6a39, \u5ddd\u4e0a" to listOf("\u6751\u4e0a\u6625\u6a39", "\u5ddd\u4e0a"),
        ).forEach { (names, expected) -> assertEquals(expected, parseNames(names), names) }
}
