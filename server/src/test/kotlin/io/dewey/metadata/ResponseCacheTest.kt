package io.dewey.metadata

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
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
}
