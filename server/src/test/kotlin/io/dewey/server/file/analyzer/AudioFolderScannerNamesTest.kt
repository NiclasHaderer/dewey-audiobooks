package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.AudioFolderScanner
import io.dewey.server.file.analyzer.impl.BookName
import kotlin.test.Test
import kotlin.test.assertEquals

class AudioFolderScannerNamesTest {
    private val asin = "B07XK4M2QD"

    private fun assertNames(vararg expected: Pair<String, BookName>) =
        expected.forEach { (folder, name) ->
            assertEquals(name, AudioFolderScanner().readBookName(folder, inSeries = true), folder)
        }

    @Test
    fun `reads what is in its place`() =
        assertNames(
            "Mort" to BookName("Mort"),
            "4 - Mort" to BookName("Mort", 4f),
            "4. Mort" to BookName("Mort", 4f),
            "Vol. 4 - Mort" to BookName("Mort", 4f),
            "Vol 4 Mort" to BookName("Mort", 4f),
            "Book 4: Mort" to BookName("Mort", 4f),
            "Book 4-Mort" to BookName("Mort", 4f),
            "#4 - Mort" to BookName("Mort", 4f),
            "4 - [REC]" to BookName("[REC]", 4f),
            "4 - (Un)arranged" to BookName("(Un)arranged", 4f),
            "0.5 - Mort" to BookName("Mort", 0.5f),
            "Mort (1987) {Ada Moss, Ben Holt} [$asin]" to
                BookName("Mort", null, 1987, listOf("Ada Moss", "Ben Holt"), asin),
            "4 - Mort [$asin] {Ada Moss} (1987)" to BookName("Mort", 4f, 1987, listOf("Ada Moss"), asin),
            "4 - Winter - Tide (Unabridged) (1987)" to BookName("Winter - Tide (Unabridged)", 4f, 1987),
            "2001 - A Space Odyssey (1968)" to BookName("2001 - A Space Odyssey", year = 1968),
            "Mort (1987) (Unabridged)" to BookName("Mort (Unabridged)", year = 1987),
            "4 - Mort - (1987)" to BookName("Mort", 4f, 1987),
            "Mort (1987) - Unabridged" to BookName("Mort - Unabridged", year = 1987),
            "Blade Runner (2049) (2017)" to BookName("Blade Runner (2049)", year = 2017),
            "Mort {Ada Moss (1987)}" to BookName("Mort", year = 1987, narrators = listOf("Ada Moss")),
            "Mort [0552131067]" to BookName("Mort", asin = "0552131067"),
            "1984 (1949)" to BookName("1984", year = 1949),
        )

    @Test
    fun `everything else belongs to the title`() =
        listOf(
            "1987 - Mort",
            "2020 - 01",
            "4 Mort",
            "04 Mort",
            "4-Mort",
            "12 Rules for Life",
            "11.22.63",
            "Mort - Vol 4",
            "Mort - 1987",
            "(1987) Mort",
            "Mort [UNABRIDGED]",
            "Book 4",
            "Book 4 (Unabridged)",
            "Book 1 of Mistborn",
            "Book 4 of 9 - Mort",
            "Book 1 & 2",
            "Book 1 and Book 2",
            "Book 1 (Unabridged) - Mort",
            "1984",
        ).forEach { assertEquals(BookName(it), AudioFolderScanner().readBookName(it, inSeries = true), it) }
}
