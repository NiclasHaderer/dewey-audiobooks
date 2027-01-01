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
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant

// Sends positions to the server. Each one is kept on the phone until the server has it, and until then a downloaded
// book shows it instead of the server's copy.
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

        // It waits on the phone to be sent.
        @SerialName("kept")
        KEPT,
    }

    // Not bound to a page or a player, so a position is still saved and sent after either is gone.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // It runs one task at a time, and the map below is only used on it, so that needs no lock.
    private val disk = BookFolders.disk

    // One send at a time, so an older position of a book never arrives after a newer one.
    private val sending = Mutex()

    // One waiting send per book, which sends the newest position once it runs.
    private val queued = HashMap<String, Deferred<Unit>>()

    fun unsent(context: Context) = UnsentPositions(File(context.filesDir, "positions"))

    fun setPosition(
        context: Context,
        ref: Ref,
        positionMs: Long,
        sessions: List<ListeningSession> = emptyList(),
    ): Deferred<Outcome> {
        val progress = Progress(positionMs, Clock.System.now(), sessions)
        return scope.async(disk) {
            val positions = unsent(context)
            val unsynced = progress.after(positions.read(ref.bookId)?.progress)
            positions.write(ref.bookId, UnsentPositions.Entry(ref.libraryId, unsynced))
            onChange?.invoke(ref.bookId, unsynced)
            try {
                queueSend(context, ref.bookId).await()
                Outcome.SENT
            } catch (_: IOException) {
                Outcome.KEPT
            }
        }
    }

    fun flush(
        context: Context,
        bookId: String,
    ): Deferred<Unit> = scope.async(disk) { queueSend(context, bookId).await() }

    // Gives up once the server cannot be reached, but a position it refuses does not hold up the others.
    fun flushAll(context: Context): Deferred<Int> =
        scope.async(disk) {
            unsent(context).bookIds().count { bookId ->
                try {
                    queueSend(context, bookId).await()
                    true
                } catch (_: ServerApi.Failed) {
                    false
                }
            }
        }

    private fun queueSend(
        context: Context,
        bookId: String,
    ) = queued.getOrPut(bookId) { scope.async { sending.withLock { sendNewest(context, bookId) } } }

    private suspend fun sendNewest(
        context: Context,
        bookId: String,
    ) {
        val positions = unsent(context)
        val newest =
            withContext(disk) {
                queued.remove(bookId)
                positions.read(bookId)
            } ?: return
        ServerApi(context).send(
            "PUT",
            "/api/libraries/${newest.libraryId}/books/$bookId/progress",
            JSONObject(appJson.encodeToString(newest.progress)),
        )
        withContext(disk) {
            // A newer position may have come in while this one was on its way.
            if (positions.read(bookId) != newest) return@withContext
            positions.remove(bookId)
            onChange?.invoke(bookId, null)
        }
    }
}
