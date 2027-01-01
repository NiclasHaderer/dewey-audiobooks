package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ListeningSessionTrackerTest {
    private val start = Instant.parse("2026-01-01T12:00:00Z")

    private val tracker = ListeningSessionTracker()

    private fun listen(
        after: Duration,
        from: Duration,
        book: String = "dune",
    ) {
        for (second in 0..60) {
            tracker.update(book, (from + second.seconds).inWholeMilliseconds, start + after + second.seconds)
        }
        tracker.pause()
    }

    @Test
    fun `a short pause and a skip stay in the session, and the pause does not count as listened`() {
        listen(after = 0.minutes, from = 0.minutes)
        listen(after = 9.minutes, from = 1.5.minutes)

        val session = tracker.current("dune").single()
        assertEquals(start, session.startedAt)
        assertEquals(start + 10.minutes, session.endedAt)
        assertEquals(2.5.minutes.inWholeMilliseconds, session.endPositionMs)
        assertEquals(2.minutes.inWholeMilliseconds, session.listenedMs)
    }

    @Test
    fun `a long break and a jump each start a session`() {
        fun startOfSession() = tracker.current("dune").single().startedAt - start

        listen(after = 0.minutes, from = 0.minutes)
        assertEquals(0.minutes, startOfSession())
        listen(after = 12.minutes, from = 1.minutes)
        assertEquals(12.minutes, startOfSession())
        listen(after = 13.minutes, from = 60.minutes)
        assertEquals(13.minutes, startOfSession())
    }

    @Test
    fun `everything listened to offline is kept, each session once`() {
        fun saved(positionMs: Long) = PlayStates.Progress(positionMs, start, tracker.current("dune"))

        listen(after = 0.minutes, from = 0.minutes)
        val first = saved(1)
        listen(after = 1.minutes, from = 1.minutes)
        val second = saved(2).after(first)
        listen(after = 30.minutes, from = 2.minutes)
        val third = saved(3).after(second)

        assertEquals(3, third.positionMs)
        assertEquals(listOf(2.minutes, 1.minutes), third.sessions.map { it.endedAt - it.startedAt })
        assertEquals(third, appJson.decodeFromString<PlayStates.Progress>(appJson.encodeToString(third)))
    }
}
