package io.dewey.server.schedules

import io.dewey.server.DeweyTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ScanScheduleTest : DeweyTest() {
    // Starts half a second before noon and goes on from there, so a cron for noon does not have to be waited for
    private val almostNoon =
        object : Clock {
            private val noon = Instant.parse("2026-06-15T12:00:00Z")
            private val started = Clock.System.now()

            override fun now() = noon - 0.5.seconds + (Clock.System.now() - started)
        }

    @Test
    fun `a new schedule replaces the one that is being waited for`() =
        runBlocking {
            val schedule = ScanSchedule(almostNoon)
            schedule.change("0 0 1 1 *")
            val ran = CompletableDeferred<Unit>()
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) { schedule.onEachRun { ran.complete(Unit) } }

            schedule.change("* * * * *")

            withTimeout(5.seconds) { ran.await() }
            waiting.cancel()
        }
}
