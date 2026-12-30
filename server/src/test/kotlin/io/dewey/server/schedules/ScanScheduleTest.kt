package io.dewey.server.schedules

import io.dewey.server.ClockBeforeNoon
import io.dewey.server.DeweyTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val NEW_YEAR = "0 0 1 1 *"
private const val EVERY_MINUTE = "* * * * *"

class ScanScheduleTest : DeweyTest() {
    private val clock by lazy { ClockBeforeNoon() }
    private val schedule by lazy { ScanSchedule(clock) }
    private val firstRun = CompletableDeferred<Instant>()

    // Comes back once the wait for the first run has begun, so what a test does next happens during it
    private suspend fun CoroutineScope.waitForRuns() =
        launch { schedule.onEachRun { firstRun.complete(clock.now()) } }.also { delay(0.2.seconds) }

    @Test
    fun `a new schedule replaces the one that is being waited for`() =
        runBlocking {
            schedule.change(NEW_YEAR)
            val waiting = waitForRuns()

            schedule.change(EVERY_MINUTE)

            withTimeout(5.seconds) { firstRun.await() }
            waiting.cancel()
        }

    @Test
    fun `turning the schedule off stops the run that is being waited for`() =
        runBlocking {
            schedule.change(EVERY_MINUTE)
            val waiting = waitForRuns()

            schedule.change(null)

            delay(clock.untilNoon() + 0.5.seconds)
            assertFalse(firstRun.isCompleted)
            waiting.cancel()
        }

    @Test
    fun `turning the schedule on starts the runs again`() =
        runBlocking {
            schedule.change(null)
            val waiting = waitForRuns()

            schedule.change(EVERY_MINUTE)

            withTimeout(5.seconds) { firstRun.await() }
            waiting.cancel()
        }

    @Test
    fun `a clock that is set back does not make a run start early`() =
        runBlocking {
            schedule.change(EVERY_MINUTE)
            val waiting = waitForRuns()

            clock.setBack(1.seconds)

            val ranAt = withTimeout(5.seconds) { firstRun.await() }
            assertTrue(ranAt >= clock.noon, "ran at $ranAt")
            waiting.cancel()
        }

    @Test
    fun `changes at the same time leave the server with the schedule that is stored`() =
        runBlocking {
            repeat(300) {
                listOf(NEW_YEAR, EVERY_MINUTE, null)
                    .map { cron -> launch(Dispatchers.IO) { schedule.change(cron) } }
                    .joinAll()
                assertEquals(ScanSchedule().cron, schedule.cron)
            }
        }
}
