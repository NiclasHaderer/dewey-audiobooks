package io.dewey.server.common.extensions

import kotlin.test.Test
import kotlin.test.assertEquals

class FuzzyTest {
    @Test
    fun `only the start of a very long query is compared`() {
        val title = "a".repeat(100)

        assertEquals(listOf(title), listOf(title).fuzzy(title + "b".repeat(5_000)) { listOf(it) })
    }
}
