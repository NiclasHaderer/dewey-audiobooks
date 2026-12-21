package io.dewey.app

import androidx.media3.common.C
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
    fun `gives up quickly on a book that never played, and keeps trying for one that did`() {
        var ready = false
        val retries = StreamRetries { ready }
        assertEquals(3, retries.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
        ready = true
        assertEquals(StreamRetries.MAX_RETRIES, retries.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
    }

    @Test
    fun `keeps trying for about three minutes`() {
        val waitedMs = (1..StreamRetries.MAX_RETRIES).sumOf { StreamRetries.delayMs(it, null)!! }
        assertEquals(181_000L, waitedMs)
    }

    @Test
    fun `retries a busy or failing server`() {
        listOf(408, 429, 500, 503).forEach { assertEquals(1_000L, StreamRetries.delayMs(1, it), "status $it") }
    }

    @Test
    fun `gives up on a request the server refuses`() {
        listOf(400, 401, 403, 404, 416).forEach { assertNull(StreamRetries.delayMs(1, it), "status $it") }
    }
}
