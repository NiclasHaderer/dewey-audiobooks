package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SleepStateTest {
    private val minute = 60_000L
    private val timer = BookPlayer.SleepState(minutes = 15, endsAt = 15 * minute, afterChapter = false)

    @Test
    fun `a running timer starts over with its full length`() {
        val restarted = timer.restarted(now = 10 * minute)!!
        assertEquals(15, restarted.minutes)
        assertEquals(25 * minute, restarted.endsAt)
    }

    @Test
    fun `a timer that just started is left alone`() {
        assertNull(timer.restarted(now = 999))
        assertEquals(15 * minute + 1000, timer.restarted(now = 1000)?.endsAt)
    }

    @Test
    fun `a timer whose time has passed is over and does not come back`() {
        assertFalse(timer.isOver(now = 15 * minute - 1))
        assertTrue(timer.isOver(now = 15 * minute))
        assertNull(timer.restarted(now = 60 * minute))
    }

    @Test
    fun `there is nothing to start over without a timer or at the end of the chapter`() {
        assertNull(BookPlayer.SleepState.OFF.restarted(now = minute))
        assertNull(BookPlayer.SleepState(null, null, afterChapter = true).restarted(now = minute))
    }

    @Test
    fun `no timer and the end of the chapter are never over`() {
        assertFalse(BookPlayer.SleepState.OFF.isOver(now = minute))
        assertFalse(BookPlayer.SleepState(null, null, afterChapter = true).isOver(now = minute))
    }
}
