package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BookDownloadWorkerTest {
    @Test
    fun `retries only the answers that can pass on their own`() {
        val statuses = listOf(302, 401, 403, 404, 408, 416, 429, 500, 502, 503, 504, 511, 530)
        assertEquals(
            listOf(302, 401, 408, 429, 502, 503, 504, 511, 530),
            statuses.filter(BookDownloadWorker::isTemporary),
        )
    }
}
