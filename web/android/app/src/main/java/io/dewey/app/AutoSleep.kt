package io.dewey.app

import kotlinx.serialization.Serializable
import java.time.LocalTime

// The page's setting for the sleep timer that starts by itself at night. Its times are local ones like "22:00".
@Serializable
class AutoSleepSettings(
    private val enabled: Boolean,
    private val from: String,
    private val to: String,
    val minutes: Int,
) {
    // A window that ends before it starts runs past midnight. One that ends when it starts lasts the whole day.
    fun isSleepTime(at: LocalTime): Boolean {
        if (!enabled) return false
        val start = LocalTime.parse(from)
        val end = LocalTime.parse(to)
        return if (start < end) at >= start && at < end else at >= start || at < end
    }
}

// Decides when the automatic sleep timer starts. That is only when playing begins during sleep time or runs into it, so
// a timer the listener turns off stays off until the book is played again.
class AutoSleepTrigger {
    private var wasSleepTime = false

    fun played() {
        wasSleepTime = false
    }

    // Checked again and again while a book plays.
    fun isDue(
        isSleepTime: Boolean,
        timerRuns: Boolean,
    ): Boolean {
        val begins = isSleepTime && !wasSleepTime
        wasSleepTime = isSleepTime
        return begins && !timerRuns
    }
}
