package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StreamRetriesTest {
    @Test
    fun `waits twice as long after each failure, up to half a minute`() {
        val delays = (1..7).map { StreamRetries.delayMs(it, null) }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), delays)
    }

    @Test
    fun `keeps trying for minutes once the buffer is empty`() {
        val waitedMs = (1..StreamRetries.MAX_RETRIES).sumOf { StreamRetries.delayMs(it, null)!! }
        assertEquals(181_000L, waitedMs)
    }

    @Test
    fun `retries a busy or failing server`() {
        listOf(401, 408, 429, 500, 503).forEach { assertEquals(1_000L, StreamRetries.delayMs(1, it), "status $it") }
    }

    @Test
    fun `gives up on a request the server refuses`() {
        listOf(400, 403, 404, 416).forEach { assertNull(StreamRetries.delayMs(1, it), "status $it") }
    }
}
