package io.dewey.server.common

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class BackgroundScopeTest {
    @Test
    fun `a failing coroutine leaves the scope and its other coroutines running`() =
        runBlocking {
            val scope = backgroundScope()
            val release = CompletableDeferred<Unit>()
            val sibling = scope.launch { release.await() }

            scope.launch { error("broken") }.join()
            release.complete(Unit)

            withTimeout(5.seconds) { sibling.join() }
            assertTrue(scope.isActive)
            assertEquals(false, sibling.isCancelled)
            scope.cancel()
        }
}
