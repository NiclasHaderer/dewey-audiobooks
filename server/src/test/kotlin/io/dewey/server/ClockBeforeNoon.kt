package io.dewey.server

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Starts two seconds before noon and goes on from there, so a cron for noon does not have to be waited for. */
class ClockBeforeNoon : Clock {
    val noon = Instant.parse("2026-06-15T12:00:00Z")
    private val started = Clock.System.now()

    @Volatile
    private var setBackBy = Duration.ZERO

    override fun now() = noon - 2.seconds + (Clock.System.now() - started) - setBackBy

    fun untilNoon() = noon - now()

    fun setBack(by: Duration) {
        setBackBy += by
    }
}
