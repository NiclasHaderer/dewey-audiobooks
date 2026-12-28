package io.dewey.metadata

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.hours
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_CACHED_BYTES = 32L * 1024 * 1024
private val ENTRY_LIFETIME = 1.hours

internal class ResponseCache(
    private val maxBytes: Long = MAX_CACHED_BYTES,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val loading = List(64) { Mutex() }

    // In access order, so the first entry is the least recently used one
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)

    suspend fun getOrLoad(
        key: String,
        load: suspend () -> String?,
    ): String? =
        cached(key) ?: loading[key.hashCode().mod(loading.size)].withLock {
            cached(key) ?: load()?.also { store(key, it) }
        }

    private fun cached(key: String): String? =
        synchronized(entries) { entries[key]?.takeUnless { it.created.elapsedNow() > ENTRY_LIFETIME }?.body }

    private fun store(
        key: String,
        body: String,
    ) = synchronized(entries) {
        entries[key] = Entry(body, timeSource.markNow())
        while (entries.entries.sumOf { (key, entry) -> key.length + entry.body.length.toLong() } > maxBytes) {
            entries.remove(entries.keys.first())
        }
    }

    private class Entry(
        val body: String,
        val created: TimeMark,
    )
}
