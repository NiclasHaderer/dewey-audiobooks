package io.dewey.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.json.JSONObject
import java.io.IOException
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

    // Not bound to a page or a player, so a position is still saved and sent after either is gone.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // It runs one task at a time, and the maps below are only used on it, so they need no lock.
    private val disk = BookFolders.disk

    // One send at a time, so an older position of a book never arrives after a newer one.
    private val sending = Mutex()

    // A book that is not downloaded has no folder to keep its position in, so it waits here until its send has been
    // tried once.
    private val notDownloaded = HashMap<String, Progress>()

    // One waiting send per book, which sends the newest position once it runs.
    private val queued = HashMap<String, Deferred<Unit>>()

    fun setPosition(
        context: Context,
        ref: Ref,
        positionMs: Long,
        sessions: List<ListeningSession> = emptyList(),
    ): Deferred<Outcome> {
        val progress = Progress(positionMs, Clock.System.now(), sessions)
        return scope.async(disk) {
            val dir = findBook(context, ref)
            if (dir == null) {
                notDownloaded[ref.bookId] = progress.after(notDownloaded[ref.bookId])
            } else {
                val unsynced = progress.after(BookFolders.readUnsynced(dir))
                BookFolders.writeUnsynced(dir, unsynced)
                onChange?.invoke(ref.bookId, unsynced)
            }
            try {
                queueSend(context, ref).await()
                Outcome.SENT
            } catch (error: IOException) {
                if (dir == null) throw error
                Outcome.KEPT
            }
        }
    }

    fun flush(
        context: Context,
        ref: Ref,
    ): Deferred<Unit> = scope.async(disk) { queueSend(context, ref).await() }

    private fun queueSend(
        context: Context,
        ref: Ref,
    ) = queued.getOrPut(ref.bookId) { scope.async { sending.withLock { sendNewest(context, ref) } } }

    private suspend fun sendNewest(
        context: Context,
        ref: Ref,
    ) {
        val newest =
            withContext(disk) {
                queued.remove(ref.bookId)
                findBook(context, ref)?.let(BookFolders::readUnsynced) ?: notDownloaded.remove(ref.bookId)
            } ?: return
        send(context, ref, newest)
        withContext(disk) {
            val dir = findBook(context, ref) ?: return@withContext
            // A newer position may have come in while this one was on its way.
            if (BookFolders.readUnsynced(dir) != newest) return@withContext
            BookFolders.clearUnsynced(dir)
            onChange?.invoke(ref.bookId, null)
        }
    }

    private fun findBook(
        context: Context,
        ref: Ref,
    ) = BookFolders.findBook(BookFolders.root(context), ref.bookId)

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
