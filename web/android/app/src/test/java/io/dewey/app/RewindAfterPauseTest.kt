package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RewindAfterPauseTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun `a short pause resumes where it stopped`() {
        assertEquals(0L, BookPlayer.rewindAfterPauseMs(0))
        assertEquals(0L, BookPlayer.rewindAfterPauseMs(5 * minute - 1))
    }

    @Test
    fun `a longer pause goes back further`() {
        assertEquals(10_000L, BookPlayer.rewindAfterPauseMs(5 * minute))
        assertEquals(15_000L, BookPlayer.rewindAfterPauseMs(hour))
        assertEquals(30_000L, BookPlayer.rewindAfterPauseMs(24 * hour))
        assertEquals(30_000L, BookPlayer.rewindAfterPauseMs(30 * 24 * hour))
    }
}
