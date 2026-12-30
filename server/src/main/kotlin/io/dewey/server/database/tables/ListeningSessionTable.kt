package io.dewey.server.database.tables

import io.dewey.models.ListeningSession
import io.dewey.server.database.extensions.timestampMillis
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.UuidTable

object ListeningSessionTable : UuidTable("listening_session") {
    val user = reference("user_id", UserTable, onDelete = ReferenceOption.CASCADE)
    val book = reference("book_id", BookTable, onDelete = ReferenceOption.SET_NULL).nullable().index()
    val library = reference("library_id", LibraryTable, onDelete = ReferenceOption.SET_NULL).nullable().index()
    val startedAt = timestampMillis("started_at")
    val endedAt = timestampMillis("ended_at")
    val startPositionMs = long("start_position_ms")
    val endPositionMs = long("end_position_ms")
    val listenedMs = long("listened_ms")

    init {
        index(false, user, startedAt)
    }
}

fun ResultRow.toListeningSession(): ListeningSession =
    ListeningSession(
        id = this[ListeningSessionTable.id].value,
        startedAt = this[ListeningSessionTable.startedAt],
        endedAt = this[ListeningSessionTable.endedAt],
        startPositionMs = this[ListeningSessionTable.startPositionMs],
        endPositionMs = this[ListeningSessionTable.endPositionMs],
        listenedMs = this[ListeningSessionTable.listenedMs],
    )
