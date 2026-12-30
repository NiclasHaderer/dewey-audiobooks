package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.ReferenceOption.SET_NULL
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.math.abs
import kotlin.uuid.Uuid

class `09_ADD_LISTENING_SESSION` : Migration() {
    private object User : UuidTable("user")

    private object Book : UuidTable("book")

    private object Library : UuidTable("library")

    private object ProgressLog : UuidTable("progress_log") {
        val user = reference("user_id", User)
        val book = reference("book_id", Book)
        val library = reference("library_id", Library)
        val positionMs = long("position_ms")
        val at = long("at")
    }

    private object ListeningSession : UuidTable("listening_session") {
        val user = reference("user_id", User, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = SET_NULL).nullable().index()
        val library = reference("library_id", Library, onDelete = SET_NULL).nullable().index()
        val startedAt = long("started_at")
        val endedAt = long("ended_at")
        val startPositionMs = long("start_position_ms")
        val endPositionMs = long("end_position_ms")
        val listenedMs = long("listened_ms")

        init {
            index(false, user, startedAt)
        }
    }

    private class Session(
        val user: Uuid,
        val book: Uuid,
        val library: Uuid,
        val startedAt: Long,
        val startPositionMs: Long,
    ) {
        var endedAt = startedAt
        var endPositionMs = startPositionMs
        var listenedMs = 0L
    }

    // The log has a position for every 15 seconds of playing, and one at each pause and seek. So a longer gap was a pause.
    override fun migrate() {
        SchemaUtils.create(ListeningSession)
        val sessions = mutableListOf<Session>()
        var lastAt = 0L
        ProgressLog
            .selectAll()
            .orderBy(ProgressLog.user to SortOrder.ASC, ProgressLog.at to SortOrder.ASC)
            .forEach { row ->
                val at = row[ProgressLog.at]
                val positionMs = row[ProgressLog.positionMs]
                val user = row[ProgressLog.user].value
                val book = row[ProgressLog.book].value
                val current = sessions.lastOrNull()
                val goesOn =
                    current != null && current.user == user && current.book == book &&
                        at - lastAt < BREAK_MS && abs(positionMs - current.endPositionMs) < JUMP_MS
                if (current != null && goesOn) {
                    val advancedMs = positionMs - current.endPositionMs
                    if (advancedMs > 0) {
                        current.listenedMs += minOf(advancedMs, at - lastAt, SAVED_EVERY_MS)
                        current.endedAt = at
                    }
                    current.endPositionMs = positionMs
                } else {
                    sessions += Session(user, book, row[ProgressLog.library].value, at, positionMs)
                }
                lastAt = at
            }
        ListeningSession.batchInsert(sessions.filter { it.listenedMs > 0 }) {
            this[ListeningSession.user] = it.user
            this[ListeningSession.book] = it.book
            this[ListeningSession.library] = it.library
            this[ListeningSession.startedAt] = it.startedAt
            this[ListeningSession.endedAt] = it.endedAt
            this[ListeningSession.startPositionMs] = it.startPositionMs
            this[ListeningSession.endPositionMs] = it.endPositionMs
            this[ListeningSession.listenedMs] = it.listenedMs
        }
        SchemaUtils.drop(ProgressLog)
    }

    private companion object {
        const val SAVED_EVERY_MS = 15_000L
        const val BREAK_MS = 10 * 60_000L
        const val JUMP_MS = 5 * 60_000L
    }
}
