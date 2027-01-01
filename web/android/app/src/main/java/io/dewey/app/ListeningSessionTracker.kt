package io.dewey.app

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class ListeningSession(
    val id: Uuid,
    val startedAt: Instant,
    val endedAt: Instant,
    val startPositionMs: Long,
    val endPositionMs: Long,
    val listenedMs: Long,
)

// Groups listening into sessions. A long break, a jump or another book starts a new one. The browser has its own
// copy in listening-session-tracker.ts.
class ListeningSessionTracker {
    private var bookId: String? = null
    private var session: ListeningSession? = null

    // A pause does not count as listened.
    private var playing = false

    fun update(
        bookId: String,
        positionMs: Long,
        now: Instant,
    ) {
        if (bookId != this.bookId) {
            this.bookId = bookId
            session = null
        }
        val current = session
        val goesOn = current != null &&
            now - current.endedAt in ZERO_TO_BREAK && abs(positionMs - current.endPositionMs) < JUMP_MS
        if (current == null || !goesOn) {
            session = ListeningSession(Uuid.random(), now, now, positionMs, positionMs, 0)
        } else {
            val listenedMs = if (playing) (now - current.endedAt).inWholeMilliseconds else 0
            session =
                current.copy(
                    endedAt = now,
                    endPositionMs = positionMs,
                    listenedMs = current.listenedMs + listenedMs,
                )
        }
        playing = true
    }

    fun pause() {
        playing = false
    }

    // Empty until some of the book has played.
    fun current(bookId: String): List<ListeningSession> =
        listOfNotNull(session?.takeIf { bookId == this.bookId && it.listenedMs > 0 })

    private companion object {
        // A clock that is set back would end the session before it started.
        val ZERO_TO_BREAK = 0.minutes..<10.minutes
        const val JUMP_MS = 5 * 60_000L
    }
}
