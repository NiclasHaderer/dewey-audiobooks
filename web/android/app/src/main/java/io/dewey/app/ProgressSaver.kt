package io.dewey.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.time.Clock

@Serializable
class ResumePoint(
    val positionMs: Long,
    val pausedAt: Long? = null,
    val ended: Boolean,
    val book: PlayingBook,
)

// Saves how far a book was heard. The phone keeps it to bring the player back after the app ended, and the server gets
// it along with what was listened to.
class ProgressSaver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onSaved: (PlayStates.Outcome?) -> Unit,
) {
    private val resumePoints = open(context)

    private val listeningSessions = ListeningSessionTracker()

    fun listened(
        book: PlayingBook,
        positionMs: Long,
    ) = listeningSessions.update(book.id, positionMs, Clock.System.now())

    fun stoppedListening() = listeningSessions.pause()

    fun save(point: ResumePoint) {
        saveOnPhone(point)
        val sessions = listeningSessions.current(point.book.id)
        val saved = PlayStates.setPosition(context, point.book.ref, point.positionMs, sessions)
        scope.launch { onSaved(runCatching { saved.await() }.getOrNull()) }
    }

    fun saveOnPhone(point: ResumePoint) = resumePoints.edit().putString(RESUME, appJson.encodeToString(point)).apply()

    fun savedOnPhone(): ResumePoint? = resumePoints.getString(RESUME, null)?.let(appJson::decodeFromString)

    fun clearPhone() = resumePoints.edit().remove(RESUME).apply()

    companion object {
        private const val RESUME = "resume"

        fun hasBook(context: Context) = open(context).contains(RESUME)

        private fun open(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    }
}
