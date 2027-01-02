package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.TrackName
import io.dewey.server.file.analyzer.impl.discNumberInFileName
import io.dewey.server.file.analyzer.impl.trackName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrackNameTest {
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
    fun `a file name can hold the number of the track`() =
        listOf(
            "01" to TrackName(null, 1),
            "01 - Ebb" to TrackName("Ebb", 1),
            "10 Ebb" to TrackName("Ebb", 10),
            "3. Ebb" to TrackName("Ebb", 3),
            "04_Ebb" to TrackName("Ebb", 4),
            "05-Ebb" to TrackName("Ebb", 5),
            "06 - 1984" to TrackName("1984", 6),
            "07 \u2013 Ebb" to TrackName("Ebb", 7),
            "Tides 07" to TrackName(null, 7),
            "tides - 08 - Ebb" to TrackName("Ebb", 8),
            "Tides 9 of 12" to TrackName(null, 9),
            "Disc 1 - 02" to TrackName(null, 2),
            "Tides CD2 03" to TrackName(null, 3),
            "01 - The CD 9 Affair" to TrackName("The CD 9 Affair", 1),
            "00 Intro" to TrackName("Intro", null),
            "Tides" to TrackName(null, null),
            "1-02 Ebb" to TrackName("1-02 Ebb", null),
            "1984" to TrackName("1984", null),
            "7th Night" to TrackName("7th Night", null),
            "Chapter 5" to TrackName("Chapter 5", null),
        ).forEach { (file, expected) ->
            assertEquals(expected, trackName(file, "Tides", listOf("Tides")), file)
        }

    @Test
    fun `a number in the title of the book is not the number of the track`() {
        fun number(
            file: String,
            book: String,
        ) = trackName(file, book, listOf(book)).number
        assertNull(number("12 Rules", "12 Rules"))
        assertNull(number("12 Rules", "12 Rules - An Antidote"))
        assertEquals(TrackName("Mort", 3), trackName("3 - Mort", "3 - Mort", listOf("Mort")))
        assertEquals(2, number("12 Rules 02", "12 Rules"))
    }
}
