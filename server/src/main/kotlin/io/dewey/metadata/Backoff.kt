package io.dewey.metadata

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val FIRST_PAUSE = 30.seconds
private val LONGEST_PAUSE = 10.minutes

// The host decides how long its own wait is, so it could be anything
private val LONGEST_REQUESTED_PAUSE = 1.hours

/** Pauses the requests to a host that refuses them, twice as long every time it does so again. */
internal class Backoff(
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private var pause = Duration.ZERO
    private var end: TimeMark? = null

    /** How long no request may be sent, or null if one may be sent now. */
    @Synchronized
    fun remaining(): Duration? = end?.let { -it.elapsedNow() }?.takeIf { it.isPositive() }

    /** Returns how long the host is left alone. [requested] is the least time it asked for. */
    @Synchronized
    fun refused(requested: Duration?): Duration {
        // The answer to a request from before the pause does not make it longer, unless the host asks for that
        val running = remaining()
        if (running == null) pause = (pause * 2).coerceIn(FIRST_PAUSE, LONGEST_PAUSE)
        val wait = maxOf(running ?: pause, requested?.coerceAtMost(LONGEST_REQUESTED_PAUSE) ?: Duration.ZERO)
        end = timeSource.markNow() + wait
        return wait
    }

    @Synchronized
    fun answered() {
        if (remaining() == null) pause = Duration.ZERO
    }
}
