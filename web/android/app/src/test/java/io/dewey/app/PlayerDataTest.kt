package io.dewey.app

import kotlinx.serialization.json.encodeToJsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlayerDataTest {
    private val fromPage =
        """{"libraryId":"l1","id":"b1","title":"Dune","artist":"Frank Herbert","skipBackMs":15000,""" +
            """"skipForwardMs":30000,"restartMs":5000,"tracks":[{"uri":"http://a/1","durationMs":60000},""" +
            """{"uri":"http://a/2","durationMs":30000}],"chapters":[{"startMs":0,"endMs":90000,"title":"One"}],""" +
            """"pageBook":{"id":"b1","authors":[{"name":"Frank Herbert"}],"coverID":null}}"""

    @Test
    fun `a stored book comes back as the page sent it`() {
        val book = appJson.decodeFromString<BookPlayer.Book>(fromPage)
        val stored = appJson.encodeToString(BookPlayer.ResumePoint(70_000, null, false, book))
        val resume = appJson.decodeFromString<BookPlayer.ResumePoint>(stored)

        assertEquals(70_000, resume.positionMs)
        assertNull(resume.pausedAt)
        assertEquals(90_000, resume.book.durationMs)
        assertEquals(1 to 10_000L, resume.book.locateTrack(70_000))
        assertEquals(appJson.parseToJsonElement(fromPage), appJson.encodeToJsonElement(resume.book))
    }

    @Test
    fun `the page is told that no sleep timer runs`() {
        val snapshot = BookPlayer.Snapshot(1_000, true, false, 1f, 1.25f, null, false)

        assertEquals(
            """{"snapshot":{"positionMs":1000,"paused":true,"loading":false,"volume":1.0,"speed":1.25,""" +
                """"asleepAt":null,"asleepAfterChapter":false}}""",
            appJson.encodeToString(BookPlayer.Change(snapshot)),
        )
    }

    @Test
    fun `events have the names the page listens for`() {
        val snapshot = BookPlayer.Snapshot(0, true, false, 1f, 1f, 5_000, false)
        val change = BookPlayer.Change(snapshot, BookPlayer.Event.PROGRESS, PlayStates.Outcome.KEPT)

        val sent = appJson.encodeToString(change)

        assertEquals(""""event":"progress","progress":"kept"}""", sent.substringAfter("},"))
    }
}
