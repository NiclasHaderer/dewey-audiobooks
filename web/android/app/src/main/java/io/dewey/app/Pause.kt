package io.dewey.app

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS

// Remembers how a book stopped, which decides where pressing play goes on.
class Pause(
    lastHeardAt: Long? = null,
    ended: Boolean = false,
) {
    var lastHeardAt = lastHeardAt
        private set

    // The player itself forgets this once its tracks are set again.
    var ended = ended
        private set

    // Whether anything played since play was last pressed. A play that only failed to connect is not a new pause.
    private var heard = false

    fun playPressed() {
        heard = false
    }

    fun heard() {
        heard = true
    }

    fun paused(now: Long) {
        if (heard) lastHeardAt = now
    }

    fun ended() {
        ended = true
    }

    // The listener picked this place, so playing starts right there.
    fun seeked() {
        lastHeardAt = null
        ended = false
    }

    // Null to go on where the book is. After a long break, a story is hard to pick up mid-sentence, so playing again
    // starts a little earlier.
    fun resumeAt(
        positionMs: Long,
        now: Long,
    ): Long? {
        if (ended) return 0
        val pausedForMs = now - (lastHeardAt ?: return null)
        return when {
            pausedForMs >= 24 * HOUR_MS -> positionMs - 30_000
            pausedForMs >= HOUR_MS -> positionMs - 15_000
            pausedForMs >= 5 * MINUTE_MS -> positionMs - 10_000
            else -> null
        }
    }
}
