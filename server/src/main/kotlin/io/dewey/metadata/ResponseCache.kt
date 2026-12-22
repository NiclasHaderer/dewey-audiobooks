package io.dewey.metadata

import io.dewey.server.common.backgroundScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.hours
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_CACHED_BYTES = 32L * 1024 * 1024
private val ENTRY_LIFETIME = 1.hours

internal class ResponseCache(
    private val maxBytes: Long = MAX_CACHED_BYTES,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val scope = backgroundScope()

    // In access order, so the eldest entry is the least recently used one
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private var cachedBytes = 0L

    suspend fun getOrLoad(
        key: String,
        load: suspend () -> String?,
    ): String? {
        val entry =
            synchronized(entries) {
                val entry =
                    entries[key]?.takeUnless { it.created.elapsedNow() > ENTRY_LIFETIME } ?: Entry(timeSource.markNow())
                        .also { entry ->
                            entries.put(key, entry)?.let { cachedBytes -= it.bytes }
                            entry.loading = scope.launch { settle(key, entry, runCatching { load() }) }
                        }
                entry.also { it.waiting++ }
            }
        try {
            return entry.body.await()
        } finally {
            synchronized(entries) { if (--entry.waiting == 0 && !entry.body.isCompleted) abandon(key, entry) }
        }
    }

    // A provider answers only a few requests a minute, so one nobody waits for any more must not take the turn of others
    private fun abandon(
        key: String,
        entry: Entry,
    ) {
        if (entries.remove(key, entry)) cachedBytes -= entry.bytes
        entry.loading.cancel()
    }

    // The cache is updated before the callers waiting on the entry resume, so a caller that retries right after a
    // failure or an empty answer starts a new request instead of finding the old entry
    private fun settle(
        key: String,
        entry: Entry,
        result: Result<String?>,
    ) {
        val body = result.getOrNull()
        synchronized(entries) {
            if (entries[key] === entry) {
                if (body == null) {
                    entries.remove(key)
                } else {
                    entry.bytes = (key.length + body.length).toLong()
                    cachedBytes += entry.bytes
                    evict()
                }
            }
        }
        entry.body.completeWith(result)
    }

    private fun evict() {
        val eldest = entries.values.iterator()
        while (cachedBytes > maxBytes && eldest.hasNext()) {
            cachedBytes -= eldest.next().bytes
            eldest.remove()
        }
    }

    private class Entry(
        val created: TimeMark,
    ) {
        val body = CompletableDeferred<String?>()
        lateinit var loading: Job
        var waiting = 0
        var bytes = 0L
    }
}
