package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PauseTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    private fun rewindAfter(pausedForMs: Long) =
        Pause(lastHeardAt = 0).resumeAt(100_000, pausedForMs)?.let { 100_000 - it }

    @Test
    fun `a short pause resumes where it stopped`() {
        assertNull(rewindAfter(0))
        assertNull(rewindAfter(5 * minute - 1))
    }

    @Test
    fun `a longer pause goes back further`() {
        assertEquals(10_000, rewindAfter(5 * minute))
        assertEquals(15_000, rewindAfter(hour))
        assertEquals(30_000, rewindAfter(24 * hour))
        assertEquals(30_000, rewindAfter(30 * 24 * hour))
    }

    @Test
    fun `a play that never got to any audio does not count as a new pause`() {
        val pause = Pause(lastHeardAt = 0)
        pause.playPressed()
        pause.paused(now = hour)
        assertEquals(85_000, pause.resumeAt(100_000, now = hour))

        pause.playPressed()
        pause.heard()
        pause.paused(now = hour)
        assertNull(pause.resumeAt(100_000, now = hour))
    }

    @Test
    fun `a finished book starts over, unless the listener picked a place`() {
        val pause = Pause(lastHeardAt = 0)
        pause.ended()
        assertEquals(0, pause.resumeAt(100_000, now = 0))

        pause.seeked()
        assertNull(pause.resumeAt(100_000, now = 24 * hour))
    }
}
