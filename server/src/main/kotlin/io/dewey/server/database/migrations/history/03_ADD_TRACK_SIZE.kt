package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.update
import java.nio.file.Path
import kotlin.io.path.fileSize

class `03_ADD_TRACK_SIZE` : Migration() {
    private object Track : UuidTable("track") {
        val path = text("path")
        val fileModifiedAt = long("file_modified_at")
        val sizeBytes = long("size_bytes").default(0)
    }

    // A file that cannot be read now keeps size 0 and loses its modification time, so the next scan analyzes it
    // again and records its size instead of skipping it as unchanged.
    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(Track).forEach { transaction.exec(it) }
        for (row in Track.select(Track.id, Track.path)) {
            val size = runCatching { Path.of(row[Track.path]).fileSize() }.getOrNull()
            Track.update({ Track.id eq row[Track.id] }) {
                if (size != null) it[sizeBytes] = size else it[fileModifiedAt] = 0
            }
        }
    }
}
