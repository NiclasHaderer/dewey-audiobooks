package io.dewey.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SleepStateTest {
    private val timer = BookPlayer.SleepState(minutes = 15, endsAt = 1_000, afterChapter = false)

    @Test
    fun `a timer is over once its end has come`() {
        assertFalse(timer.isOver(now = 999))
        assertTrue(timer.isOver(now = 1_000))
    }

    @Test
    fun `no timer and the end of the chapter are never over`() {
        assertFalse(BookPlayer.SleepState.OFF.isOver(now = 1_000))
        assertFalse(BookPlayer.SleepState(null, null, afterChapter = true).isOver(now = 1_000))
    }
}
