package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.history.`03_ADD_TRACK_SIZE`
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.io.path.absolutePathString
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class AddTrackSizeMigrationTest : DeweyTest() {
    @Test
    fun `tracks get the size of their file and unreadable ones are analyzed again`() {
        val modified = Instant.fromEpochMilliseconds(5_000)
        val file = dataDir.resolve("present.mp3").apply { writeBytes(ByteArray(1234)) }
        val libId = newLibrary("lib")
        val bookId = newBook("Dune", libId)
        val present = newTrack("present", file.absolutePathString(), bookId, libId, fileModifiedAt = modified)
        val gone = dataDir.resolve("gone.mp3").absolutePathString()
        val missing = newTrack("missing", gone, bookId, libId, fileModifiedAt = modified)
        transaction(database) { exec("ALTER TABLE track DROP COLUMN size_bytes") }

        transaction(database) { `03_ADD_TRACK_SIZE`().migrate() }

        verifySchema(database, config.sqliteFile)
        val rows =
            transaction(database) {
                TrackTable.selectAll().associate {
                    it[TrackTable.id].value to (it[TrackTable.sizeBytes] to it[TrackTable.fileModifiedAt])
                }
            }
        assertEquals(1234L to modified, rows[present])
        assertEquals(0L to Instant.fromEpochMilliseconds(0), rows[missing])
    }
}
