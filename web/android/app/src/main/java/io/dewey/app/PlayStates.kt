package io.dewey.app

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.time.Clock
import kotlin.time.Instant

// Sends positions to the server. A downloaded book keeps its position in its folder until the server has it, and until
// then that position wins over the server's copy.
object PlayStates {
    @Volatile
    var onChange: ((bookId: String, unsynced: Progress?) -> Unit)? = null

    @Serializable
    data class Progress(
        val positionMs: Long,
        val at: Instant,
        val sessions: List<ListeningSession>,
    ) {
        fun after(kept: Progress?): Progress {
            val ids = sessions.map { it.id }
            return copy(sessions = kept?.sessions.orEmpty().filter { it.id !in ids } + sessions)
        }
    }

    class Ref(
        val libraryId: String,
        val bookId: String,
    )

    @Serializable
    enum class Outcome {
        // The server has the position.
        @SerialName("sent")
        SENT,

        // A downloaded book waits to send it.
        @SerialName("kept")
        KEPT,
    }

    // Not the disk queue, because a slow server would block the downloads. One thread keeps the positions in order.
    private val network = Executors.newSingleThreadExecutor()

    // A book that is not downloaded has no folder to keep its position in, so it waits here until its send has been
    // tried once.
    private val notDownloaded = HashMap<String, Progress>()

    // One waiting send per book, which sends the newest position once it runs.
    private val queued = HashMap<String, CompletableFuture<Unit>>()

    fun setPosition(
        context: Context,
        ref: Ref,
        positionMs: Long,
        sessions: List<ListeningSession> = emptyList(),
    ): CompletableFuture<Outcome> {
        val progress = Progress(positionMs, Clock.System.now(), sessions)
        val outcome = CompletableFuture<Outcome>()
        BookFolders.disk.execute {
            val dir = findBook(context, ref)
            if (dir == null) {
                synchronized(notDownloaded) { notDownloaded[ref.bookId] = progress.after(notDownloaded[ref.bookId]) }
            } else {
                val unsynced = progress.after(BookFolders.readUnsynced(dir))
                BookFolders.writeUnsynced(dir, unsynced)
                onChange?.invoke(ref.bookId, unsynced)
            }
            flush(context, ref).whenComplete { _, error ->
                when {
                    error == null -> outcome.complete(Outcome.SENT)
                    dir != null && error is IOException -> outcome.complete(Outcome.KEPT)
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

    private fun flushNow(
        context: Context,
        ref: Ref,
    ) {
        val kept = onDisk { findBook(context, ref)?.let(BookFolders::readUnsynced) }
        if (kept == null) {
            val pending = synchronized(notDownloaded) { notDownloaded.remove(ref.bookId) } ?: return
            return send(context, ref, pending)
        }
        send(context, ref, kept)
        onDisk {
            val dir = findBook(context, ref) ?: return@onDisk
            // A newer position may have come in while this one was on its way.
            if (BookFolders.readUnsynced(dir) != kept) return@onDisk
            BookFolders.clearUnsynced(dir)
            onChange?.invoke(ref.bookId, null)
        }
    }

    private fun findBook(
        context: Context,
        ref: Ref,
    ) = BookFolders.findBook(BookFolders.root(context), ref.bookId)

    private fun <T> onDisk(task: () -> T): T = BookFolders.disk.submit<T>(task).get()

    private fun send(
        context: Context,
        ref: Ref,
        progress: Progress,
    ) = ServerApi(context).send(
        "PUT",
        "/api/libraries/${ref.libraryId}/books/${ref.bookId}/progress",
        JSONObject(appJson.encodeToString(progress)),
    )
}
