package io.dewey.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalTime

class AutoSleepTest {
    private fun within(
        from: String,
        to: String,
        time: String,
        enabled: Boolean = true,
    ) = AutoSleepSettings(enabled, from, to, 30).isSleepTime(LocalTime.parse(time))

    @Test
    fun `a window within one day includes its start but not its end`() {
        assertFalse(within("13:00", "15:00", "12:59"))
        assertTrue(within("13:00", "15:00", "13:00"))
        assertTrue(within("13:00", "15:00", "14:59:59"))
        assertFalse(within("13:00", "15:00", "15:00"))
    }

    @Test
    fun `a window that ends before it starts runs past midnight`() {
        assertFalse(within("22:00", "06:00", "21:59:59"))
        assertTrue(within("22:00", "06:00", "22:00"))
        assertTrue(within("22:00", "06:00", "00:00"))
        assertFalse(within("22:00", "06:00", "06:00"))
    }

    @Test
    fun `a window that ends when it starts lasts the whole day`() {
        assertTrue(within("22:00", "22:00", "12:00"))
    }

    @Test
    fun `it is never sleep time while the setting is off`() {
        assertFalse(within("22:00", "06:00", "23:00", enabled = false))
    }

    @Test
    fun `playing during sleep time starts a timer once, and again when the book is played again`() {
        val trigger = AutoSleepTrigger()
        assertTrue(trigger.isDue(isSleepTime = true, timerRuns = false))
        assertFalse(trigger.isDue(isSleepTime = true, timerRuns = false))

        trigger.played()
        assertTrue(trigger.isDue(isSleepTime = true, timerRuns = false))
    }

    @Test
    fun `a book that already plays gets its timer when sleep time begins`() {
        val trigger = AutoSleepTrigger()
        assertFalse(trigger.isDue(isSleepTime = false, timerRuns = false))
        assertTrue(trigger.isDue(isSleepTime = true, timerRuns = false))
    }

    @Test
    fun `a timer the listener picked is left alone, also after they turn it off`() {
        val trigger = AutoSleepTrigger()
        assertFalse(trigger.isDue(isSleepTime = true, timerRuns = true))
        assertFalse(trigger.isDue(isSleepTime = true, timerRuns = false))
    }
}
