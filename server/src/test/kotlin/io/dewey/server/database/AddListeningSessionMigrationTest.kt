package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.history.`09_ADD_LISTENING_SESSION`
import io.dewey.server.database.tables.ListeningSessionTable
import io.dewey.server.database.tables.toListeningSession
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newUser
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND

class AddListeningSessionMigrationTest : DeweyTest() {
    private object ProgressLog : UuidTable("progress_log") {
        val user = uuid("user_id")
        val book = uuid("book_id")
        val library = uuid("library_id")
        val positionMs = long("position_ms")
        val at = long("at")
    }

    @Test
    fun `the logged positions become sessions`() {
        val library = newLibrary("lib")
        val listener = newUser("listener")
        val dune = newBook("Dune", library)
        val messiah = newBook("Dune Messiah", library)
        val positions =
            listOf(
                Triple(dune, 0L, 0L),
                Triple(dune, 15 * SECOND, 15 * SECOND),
                // A pause of five minutes, saved at its start and end
                Triple(dune, 5 * MINUTE, 15 * SECOND),
                Triple(dune, 5 * MINUTE + 15 * SECOND, 30 * SECOND),
                // A pause that ends with a skip ahead
                Triple(dune, 9 * MINUTE, 4 * MINUTE),
                // A jump
                Triple(dune, 9 * MINUTE + 1 * SECOND, 60 * MINUTE),
                Triple(dune, 9 * MINUTE + 11 * SECOND, 60 * MINUTE + 20 * SECOND),
                // Opened, but never played
                Triple(messiah, 10 * MINUTE, 0L),
                // A long break
                Triple(dune, 60 * MINUTE, 61 * MINUTE),
                Triple(dune, 60 * MINUTE + 15 * SECOND, 61 * MINUTE + 15 * SECOND),
            )
        transaction(database) {
            SchemaUtils.drop(ListeningSessionTable)
            SchemaUtils.create(ProgressLog)
            for ((loggedBook, loggedAt, position) in positions) {
                ProgressLog.insert {
                    it[user] = listener
                    it[book] = loggedBook
                    it[ProgressLog.library] = library
                    it[positionMs] = position
                    it[at] = loggedAt
                }
            }
        }

        transaction(database) { `09_ADD_LISTENING_SESSION`().migrate() }

        verifySchema(database, config.sqliteFile)
        val sessions =
            transaction(database) {
                ListeningSessionTable
                    .selectAll()
                    .orderBy(ListeningSessionTable.startedAt to SortOrder.ASC)
                    .map { it.toListeningSession() }
            }
        assertEquals(
            listOf(
                listOf(0, 9 * MINUTE, 0, 4 * MINUTE, 45 * SECOND),
                // Played at twice the speed
                listOf(
                    9 * MINUTE + 1 * SECOND,
                    9 * MINUTE + 11 * SECOND,
                    60 * MINUTE,
                    60 * MINUTE + 20 * SECOND,
                    10 * SECOND,
                ),
                listOf(
                    60 * MINUTE,
                    60 * MINUTE + 15 * SECOND,
                    61 * MINUTE,
                    61 * MINUTE + 15 * SECOND,
                    15 * SECOND,
                ),
            ),
            sessions.map {
                listOf(
                    it.startedAt.toEpochMilliseconds(),
                    it.endedAt.toEpochMilliseconds(),
                    it.startPositionMs,
                    it.endPositionMs,
                    it.listenedMs,
                )
            },
        )
    }
}
