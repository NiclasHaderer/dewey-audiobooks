package io.dewey.app

import kotlinx.serialization.json.JsonNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlayingBookTest {
    private val book =
        PlayingBook(
            libraryId = "library",
            id = "book",
            title = "Dune",
            artist = "Frank Herbert",
            skipBackMs = 15_000,
            skipForwardMs = 30_000,
            restartMs = 5_000,
            tracks = List(2) { PlayingBook.Track("track-$it", durationMs = 60_000) },
            chapters = List(3) { PlayingBook.Chapter(it * 40_000L, (it + 1) * 40_000L, "Chapter $it") },
            pageBook = JsonNull,
        )

    @Test
    fun `a position of the book lies in one of its tracks`() {
        assertEquals(0 to 59_999L, book.locateTrack(59_999))
        assertEquals(1 to 0L, book.locateTrack(60_000))
    }

    @Test
    fun `previous restarts the chapter, or goes back one when it has barely started`() {
        assertEquals(40_000, book.previousChapterMs(46_000))
        assertEquals(0, book.previousChapterMs(45_000))
        assertNull(book.previousChapterMs(1_000))
    }

    @Test
    fun `there is no chapter after the last`() {
        assertEquals(80_000, book.nextChapterMs(46_000))
        assertNull(book.nextChapterMs(90_000))
    }
}
