package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.ListeningSession
import io.dewey.client.models.ProgressUpdate
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.registerWithAccess
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class ListenedBooksTest : DeweyTest() {
    @Test
    fun `books are ranked by the time listened between two days`() =
        deweyServer {
            val library = newLibrary("lib", folders = listOf("/media/books"))
            val listener = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READONLY))
            val books =
                listOf("Dune", "Emma").associateWith { title ->
                    newBook(title, library).also {
                        newTrack("t", "/media/books/$title/1.mp3", it, library, trackNr = 1)
                    }
                }

            suspend fun listen(
                title: String,
                day: Int,
                minutes: Int,
            ) {
                val start = LocalDate(2026, 5, day).atStartOfDayIn(TimeZone.of(ZONE))
                val listenedMs = minutes.minutes.inWholeMilliseconds
                val session =
                    ListeningSession(
                        id = Uuid.random(),
                        startedAt = start,
                        endedAt = start + minutes.minutes,
                        startPositionMs = 0,
                        endPositionMs = 1_000,
                        listenedMs = listenedMs,
                    )
                val update = ProgressUpdate(at = Clock.System.now(), positionMs = 1_000, sessions = listOf(session))
                api.setBookProgress(books.getValue(title), library, update, listener)
            }

            suspend fun ranking(
                from: LocalDate? = null,
                to: LocalDate? = null,
                limit: Int = 20,
            ) = api
                .listListenedBooks(from = from, limit = limit, timeZone = ZONE, to = to, headers = listener)
                .body()
                .map { it.book.title to it.listenedMs.toInt() / 60_000 }

            listen("Dune", day = 1, minutes = 50)
            listen("Emma", day = 2, minutes = 20)
            listen("Emma", day = 3, minutes = 20)
            listen("Dune", day = 3, minutes = 5)

            assertEquals(listOf("Dune" to 55, "Emma" to 40), ranking())
            assertEquals(listOf("Emma" to 40, "Dune" to 5), ranking(from = LocalDate(2026, 5, 2)))
            assertEquals(listOf("Emma" to 20), ranking(LocalDate(2026, 5, 2), LocalDate(2026, 5, 2)))
            assertEquals(listOf("Dune" to 55), ranking(limit = 1))

            val dune = books.getValue("Dune")
            transaction { BookTable.update({ BookTable.id eq dune }) { it[deferDeletionUntil] = Clock.System.now() } }
            assertEquals(listOf("Emma" to 40), ranking(limit = 1), "a book whose files are gone is not listed")
            transaction { BookTable.deleteWhere { BookTable.id eq dune } }
            assertEquals(listOf("Emma" to 40), ranking())
        }

    private companion object {
        const val ZONE = "Pacific/Auckland"
    }
}
