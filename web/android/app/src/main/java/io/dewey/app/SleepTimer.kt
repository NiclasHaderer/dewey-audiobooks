package io.dewey.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalTime

private const val SECOND_MS = 1000L
private const val MINUTE_MS = 60_000L
private const val NATURAL_STEP_MS = 5_000L

@Serializable
class SleepState(
    val minutes: Int?,
    val endsAt: Long?,
    val afterChapter: Boolean,
) {
    val isOff get() = endsAt == null && !afterChapter

    fun isOver(now: Long) = endsAt != null && endsAt <= now

    // Null if there is no time to start over. A moving phone asks several times a second, and the timer only has to
    // be right to the second.
    fun restarted(now: Long): SleepState? {
        if (minutes == null || endsAt == null || isOver(now)) return null
        val next = now + minutes * MINUTE_MS
        return if (next - endsAt < SECOND_MS) null else SleepState(minutes, next, afterChapter = false)
    }

    companion object {
        val OFF = SleepState(null, null, false)
    }
}

// Ends playback after some time or with the chapter. The player tells it what happens to the book, and it runs on the
// player's thread.
class SleepTimer(
    context: Context,
    private val scope: CoroutineScope,
    private val isPlaying: () -> Boolean,
    private val onChange: () -> Unit,
    private val onAsleep: () -> Unit,
) {
    private val storage = AppStorage(context)

    private val phone = PhoneActivity(context, ::restart)

    private val autoStart = AutoSleepTrigger()

    private var countdown: Job? = null

    // Kept across a stall, because a chapter can end during one.
    private var lastPositionMs: Long? = null

    var sleep = SleepState.OFF
        private set

    fun set(next: SleepState) {
        countdown?.cancel()
        sleep = next
        countdown =
            next.endsAt?.let {
                scope.launch {
                    delay(it - System.currentTimeMillis())
                    fallAsleep()
                }
            }
        listenForActivity()
        onChange()
    }

    fun played() {
        // The countdown stands still while a paused phone is in deep sleep, so it is set again.
        set(if (sleep.isOver(System.currentTimeMillis())) SleepState.OFF else sleep)
        autoStart.played()
        startAutomatically()
        restart()
    }

    fun bookChanged() {
        autoStart.played()
        lastPositionMs = null
    }

    // Called again and again while a book plays.
    fun check() {
        startAutomatically()
        listenForActivity()
        if (phone.inUse) restart()
    }

    // The position grows by a fraction of a second between calls while playing, more only for a seek. A seek past the
    // end of the chapter is not the chapter running out, so the sleep then waits for the end of the new one.
    fun follow(
        book: PlayingBook,
        positionMs: Long,
    ) {
        val fromMs = lastPositionMs ?: positionMs
        val ranOut = positionMs - fromMs in 1..NATURAL_STEP_MS && book.chapterAt(positionMs) != book.chapterAt(fromMs)
        if (sleep.afterChapter && ranOut) fallAsleep()
        lastPositionMs = positionMs.takeIf { isPlaying() }
    }

    fun restart() {
        val next = sleep.restarted(System.currentTimeMillis()) ?: return
        if (storage.appSettings().resetSleepOnActivity) set(next)
    }

    fun listenForActivity() {
        val timerRuns = isPlaying() && sleep.endsAt != null
        val settings = storage.appSettings()
        phone.listen(settings.motionSensitivity.takeIf { timerRuns && settings.resetSleepOnActivity })
    }

    private fun startAutomatically() {
        val autoSleep = storage.appSettings().autoSleep ?: return
        if (!autoStart.isDue(autoSleep.isSleepTime(LocalTime.now()), timerRuns = !sleep.isOff)) return
        set(
            SleepState(
                autoSleep.minutes,
                System.currentTimeMillis() + autoSleep.minutes * MINUTE_MS,
                afterChapter = false,
            ),
        )
    }

    private fun fallAsleep() {
        set(SleepState.OFF)
        onAsleep()
    }
}
