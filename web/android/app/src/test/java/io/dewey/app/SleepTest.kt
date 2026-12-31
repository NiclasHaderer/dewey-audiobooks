package io.dewey.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SleepTest {
    @Test
    fun `a timer is over once its time has passed`() {
        val timer = BookPlayer.Sleep(endsAt = 1000, afterChapter = false)
        assertFalse(timer.isOver(now = 999))
        assertTrue(timer.isOver(now = 1000))
    }

    @Test
    fun `a timer for the end of the chapter has no time to pass`() {
        assertFalse(BookPlayer.Sleep(endsAt = null, afterChapter = true).isOver(now = 1000))
    }
}
