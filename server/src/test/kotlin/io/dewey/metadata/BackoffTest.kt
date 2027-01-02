package io.dewey.metadata

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class BackoffTest {
    private val time = TestTimeSource()
    private val backoff = Backoff(time)

    @Test
    fun `the pauses double up to ten minutes and start over after an answer`() {
        val pauses = List(7) { backoff.refused(null).also { time += it } }

        assertEquals(listOf(30, 60, 120, 240, 480, 600, 600).map { it.seconds }, pauses)
        backoff.answered()
        assertEquals(30.seconds, backoff.refused(null))
    }

    @Test
    fun `answers that come in during a pause do not change it`() {
        backoff.refused(null)
        time += 10.seconds

        backoff.answered()
        backoff.refused(null)

        assertEquals(20.seconds, backoff.remaining())
        time += 20.seconds
        assertNull(backoff.remaining())
        assertEquals(60.seconds, backoff.refused(null))
    }

    @Test
    fun `a host can ask for a longer pause while one is running`() {
        backoff.refused(null)

        assertEquals(5.minutes, backoff.refused(5.minutes))
        assertEquals(5.minutes, backoff.remaining())
    }

    @Test
    fun `a host can ask for a longer pause, but not for a shorter one or for days`() {
        assertEquals(5.minutes, backoff.refused(5.minutes).also { time += it })
        assertEquals(60.seconds, backoff.refused(1.seconds).also { time += it })
        assertEquals(60.minutes, backoff.refused(Long.MAX_VALUE.seconds))
    }
}
