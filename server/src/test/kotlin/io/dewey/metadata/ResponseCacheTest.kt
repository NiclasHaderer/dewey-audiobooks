package io.dewey.metadata

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class ResponseCacheTest {
    private val cache = ResponseCache()
    private val loads = CopyOnWriteArrayList<String>()

    private suspend fun load(
        key: String,
        body: suspend (String) -> String? = { it },
    ): String? =
        cache.getOrLoad(key) {
            loads += key
            body(key)
        }

    @Test
    fun `a repeated lookup is answered from the cache`() =
        runBlocking {
            load("book-1")
            load("book-1")

            assertEquals(listOf("book-1"), loads)
        }

    @Test
    fun `answers of different keys do not share an entry`() =
        runBlocking {
            load("book-1@US")
            load("book-1@DE")

            assertEquals(listOf("book-1@US", "book-1@DE"), loads)
        }

    @Test
    fun `concurrent callers share a single request`() =
        runBlocking {
            val released = CompletableDeferred<Unit>()

            val callers = (1..5).map {
                async {
                    load("book-1") {
                        released.await()
                        it
                    }
                }
            }
            while (loads.isEmpty()) delay(1)
            released.complete(Unit)

            assertEquals(List(5) { "book-1" }, callers.map { it.await() })
            assertEquals(1, loads.size)
        }

    @Test
    fun `a caller waiting for a request that is given up on starts its own`() =
        runBlocking {
            val givesUp = launch { load("book-1") { awaitCancellation() } }
            while (loads.isEmpty()) delay(1)
            val stays = async(start = CoroutineStart.UNDISPATCHED) { load("book-1") }

            givesUp.cancelAndJoin()

            assertEquals("book-1", withTimeout(5.seconds) { stays.await() })
            assertEquals(2, loads.size)
        }

    @Test
    fun `a failed lookup keeps its exception and is not cached`() =
        runBlocking {
            val attempts = AtomicInteger()
            val failing: suspend (String) -> String? = {
                if (attempts.incrementAndGet() == 1) throw IOException("provider is down") else it
            }

            val failure = assertFailsWith<IOException> { load("book-1", failing) }

            assertEquals("provider is down", failure.message)
            assertEquals("book-1", load("book-1", failing))
        }

    @Test
    fun `an entry is loaded again once its lifetime is over`() =
        runBlocking {
            val time = TestTimeSource()
            val cache = ResponseCache(timeSource = time)
            var version = 0

            repeat(2) { cache.getOrLoad("book-1") { "${++version}" } }
            time += 61.minutes

            assertEquals("2", cache.getOrLoad("book-1") { "${++version}" })
        }

    @Test
    fun `the least recently used entry makes room for a new one`() =
        runBlocking {
            val cache = ResponseCache(maxBytes = 4)
            val loaded = mutableListOf<String>()

            for (key in listOf("a", "b", "a", "c", "a", "b")) cache.getOrLoad(key) { key.also { loaded += it } }

            assertEquals(listOf("a", "b", "c", "b"), loaded)
        }

    @Test
    fun `a lookup which finds nothing is not cached`() =
        runBlocking {
            assertNull(load("book-1") { null })
            assertNull(load("book-1") { null })

            assertEquals(listOf("book-1", "book-1"), loads)
        }

    @Test
    fun `a lookup everybody gave up on is cancelled and starts anew for the next caller`() =
        runBlocking {
            val cancelled = CompletableDeferred<Unit>()
            val givesUp =
                launch {
                    load("book-1") {
                        suspendCancellableCoroutine { it.invokeOnCancellation { cancelled.complete(Unit) } }
                    }
                }
            while (loads.isEmpty()) delay(1)

            givesUp.cancelAndJoin()

            withTimeout(5.seconds) { cancelled.await() }
            assertEquals("book-1", load("book-1"))
        }

    @Test
    fun `the size of the keys counts as well`() =
        runBlocking {
            val cache = ResponseCache(maxBytes = 100)
            var loaded = 0

            repeat(2) { for (key in listOf("a", "b")) cache.getOrLoad(key.repeat(60)) { "${++loaded}" } }

            assertEquals(4, loaded)
        }
}
