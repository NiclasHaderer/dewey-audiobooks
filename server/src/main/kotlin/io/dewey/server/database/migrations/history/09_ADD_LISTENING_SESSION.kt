package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.ReferenceOption.SET_NULL
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

class `09_ADD_LISTENING_SESSION` : Migration() {
    private object User : UuidTable("user")

    private object Book : UuidTable("book")

    private object Library : UuidTable("library")

    private object ProgressLog : UuidTable("progress_log")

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

    override fun migrate() {
        SchemaUtils.create(ListeningSession)
        SchemaUtils.drop(ProgressLog)
    }
}
