package io.dewey.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

// The app's half of what the page's bookDownloads.setPosition does on the web. The server cannot take a position while
// offline, so a downloaded book keeps it in its record until the server has it, and the record wins over the server's
// copy until then. The player writes positions while no page runs, so in the app all of this lives here, and the page
// only shows what the records say.
object PlayStates {
    // Set while the app's page is open, which shows a downloaded book's position from its record.
    @Volatile
    var onChange: ((bookId: String, unsyncedPositionMs: Long?) -> Unit)? = null

    private const val UNSYNCED = "unsyncedPositionMs"

    class Ref(
        val libraryId: String,
        val bookId: String,
    )

    // Sends wait for the server, up to its timeouts when it cannot be reached, so they keep off the disk queue that the
    // page's downloads wait on. One at a time, so they reach the server in the order the positions came.
    private val network = Executors.newSingleThreadExecutor()

    // A book without a record has nowhere to keep its position, so it waits here until its send has been tried once.
    private val unrecorded = HashMap<String, Long>()

    // A send that has not started yet takes along every position that comes before it starts, so a server that cannot be
    // reached gets one try per book at a time, not one per position written meanwhile.
    private val queued = HashMap<String, CompletableFuture<Unit>>()

    // "sent" once the server has the position, "kept" while a downloaded book waits to send it.
    fun setPosition(
        context: Context,
        ref: Ref,
        positionMs: Long,
    ): CompletableFuture<String> {
        val outcome = CompletableFuture<String>()
        BookFolders.disk.execute {
            val found = BookFolders.findRecord(context, ref.bookId)
            if (found == null) {
                synchronized(unrecorded) { unrecorded[ref.bookId] = positionMs }
            } else {
                write(found.first, found.second, positionMs, ref.bookId)
            }
            flush(context, ref).whenComplete { _, error ->
                when {
                    error == null -> outcome.complete("sent")
                    found != null && error is IOException -> outcome.complete("kept")
                    else -> outcome.completeExceptionally(error)
                }
            }
        }
        return outcome
    }

    fun flush(
        context: Context,
        ref: Ref,
    ): CompletableFuture<Unit> =
        synchronized(queued) {
            queued[ref.bookId]?.let { return it }
            val sent = CompletableFuture<Unit>()
            queued[ref.bookId] = sent
            network.execute {
                synchronized(queued) { queued.remove(ref.bookId) }
                try {
                    sent.complete(flushNow(context, ref))
                } catch (error: Exception) {
                    sent.completeExceptionally(error)
                }
            }
            sent
        }

    // The page saves a record from its own copy, whose position may be older than the one written here.
    fun keepUnsynced(
        dir: File,
        record: JSONObject,
    ): JSONObject {
        val kept = BookFolders.readRecord(dir)?.let(::JSONObject)?.unsynced()
        return record.apply { if (kept == null) remove(UNSYNCED) else put(UNSYNCED, kept) }
    }

    private fun JSONObject.unsynced(): Long? = if (has(UNSYNCED)) getLong(UNSYNCED) else null

    private fun flushNow(
        context: Context,
        ref: Ref,
    ) {
        val kept = onDisk { BookFolders.findRecord(context, ref.bookId)?.second?.unsynced() }
        if (kept == null) {
            val pending = synchronized(unrecorded) { unrecorded.remove(ref.bookId) } ?: return
            return send(context, ref, pending)
        }
        send(context, ref, kept)
        // A newer position may have come in while this one was on its way.
        onDisk {
            val (dir, current) = BookFolders.findRecord(context, ref.bookId) ?: return@onDisk
            if (current.unsynced() == kept) write(dir, current, null, ref.bookId)
        }
    }

    private fun <T> onDisk(task: () -> T): T = BookFolders.disk.submit<T>(task).get()

    private fun send(
        context: Context,
        ref: Ref,
        positionMs: Long,
    ) = ServerApi(context).send(
        "PUT",
        "/api/libraries/${ref.libraryId}/books/${ref.bookId}/progress",
        JSONObject().put("positionMs", positionMs),
    )

    private fun write(
        dir: File,
        record: JSONObject,
        positionMs: Long?,
        bookId: String,
    ) {
        if (positionMs == null) record.remove(UNSYNCED) else record.put(UNSYNCED, positionMs)
        BookFolders.writeRecord(dir, record.toString())
        onChange?.invoke(bookId, positionMs)
    }
}
