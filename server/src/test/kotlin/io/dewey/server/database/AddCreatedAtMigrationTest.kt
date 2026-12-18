package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.history.`05_ADD_CREATED_AT`
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.LibraryEntityTable
import io.dewey.server.database.tables.SeriesTable
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.newTrack
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class AddCreatedAtMigrationTest : DeweyTest() {
    @Test
    fun `books date from their oldest file and series and authors from their oldest book`() {
        val libId = newLibrary("lib")
        val author = newAuthor("Frank Herbert", libId)
        val series = newSeries("Dune", libId)
        val dune = newBook("Dune", libId, authors = listOf(author), series = listOf(series))
        val messiah = newBook("Dune Messiah", libId, authors = listOf(author), series = listOf(series))
        val fileless = newBook("Fileless", libId)
        newTrack("1", "/media/lib/dune-1.mp3", dune, libId, fileModifiedAt = Instant.fromEpochMilliseconds(3_000))
        newTrack("2", "/media/lib/dune-2.mp3", dune, libId, fileModifiedAt = Instant.fromEpochMilliseconds(2_000))
        newTrack("3", "/media/lib/messiah.mp3", messiah, libId, fileModifiedAt = Instant.fromEpochMilliseconds(5_000))
        newTrack("4", "/media/lib/dune-unreadable.mp3", dune, libId, fileModifiedAt = Instant.fromEpochMilliseconds(0))
        val unreadable = newBook("Unreadable", libId)
        newTrack("5", "/media/lib/unreadable.mp3", unreadable, libId, fileModifiedAt = Instant.fromEpochMilliseconds(0))
        transaction(database) {
            for (table in listOf("book", "series", "author")) {
                exec("DROP INDEX ${table}_created_at")
                exec("ALTER TABLE $table DROP COLUMN created_at")
            }
        }
        val before = Clock.System.now()

        transaction(database) { `05_ADD_CREATED_AT`().migrate() }

        verifySchema(database, config.sqliteFile)
        val indices =
            transaction(database) {
                exec("SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE '%created_at'") { rs ->
                    generateSequence { if (rs.next()) rs.getString(1) else null }.toSet()
                }
            }
        assertEquals(setOf("book_created_at", "series_created_at", "author_created_at"), indices)
        assertEquals(Instant.fromEpochMilliseconds(2_000), createdAt(BookTable, dune))
        assertEquals(Instant.fromEpochMilliseconds(5_000), createdAt(BookTable, messiah))
        assertEquals(Instant.fromEpochMilliseconds(2_000), createdAt(SeriesTable, series))
        assertEquals(Instant.fromEpochMilliseconds(2_000), createdAt(AuthorTable, author))
        assertTrue(createdAt(BookTable, fileless) >= before - 1.seconds)
        assertTrue(createdAt(BookTable, unreadable) >= before - 1.seconds)
    }

    private fun createdAt(
        table: LibraryEntityTable,
        id: Uuid,
    ): Instant =
        transaction(database) { table.select(table.createdAt).where { table.id eq id }.single()[table.createdAt] }
}
