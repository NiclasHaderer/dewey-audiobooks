package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.Order
import io.dewey.client.models.ProgressUpdate
import io.dewey.client.models.SetFinished
import io.dewey.client.models.Sort
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.LibraryEntityTable
import io.dewey.server.database.tables.SeriesTable
import io.dewey.server.database.tables.replaceBookSeries
import io.dewey.server.deweyServer
import io.dewey.server.grant
import io.dewey.server.login
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.newTrack
import io.dewey.server.register
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RecentlyAddedTest : DeweyTest() {
    @Test
    fun `lists across libraries cover every readable library and sort by when things were added`() =
        deweyServer {
            val first = newLibrary("first")
            val second = newLibrary("second")
            val unreadable = newLibrary("unreadable")
            val author = newAuthor("Old Author", first)
            val series = newSeries("New Series", second)
            addedAt(AuthorTable, author, 1)
            addedAt(SeriesTable, series, 3)
            addedAt(BookTable, newBook("Old", first, authors = listOf(author)), 1)
            addedAt(BookTable, newBook("New", second, series = listOf(series)), 2)
            addedAt(BookTable, newBook("Unreadable", unreadable), 4)
            register("listener")
            grant("listener", first, LibraryPermissionLevel.READONLY)
            grant("listener", second, LibraryPermissionLevel.READONLY)
            val token = bearer(login("listener"))

            val books = api.listBooksInAllLibraries(sort = Sort.ADDED, order = Order.DESC, headers = token).body()
            assertEquals(
                listOf("New" to 2L, "Old" to 1L),
                books.items.map { it.title to it.addedAt.toEpochMilliseconds() },
            )
            assertEquals(2, books.total)

            val allSeries = api.listSeriesInAllLibraries(sort = Sort.ADDED, order = Order.DESC, headers = token).body()
            assertEquals(
                listOf("New Series" to 3L),
                allSeries.items.map { it.title to it.addedAt.toEpochMilliseconds() },
            )

            val authors = api.listAuthorsInAllLibraries(sort = Sort.ADDED, order = Order.DESC, headers = token).body()
            assertEquals(listOf("Old Author" to 1L), authors.items.map { it.name to it.addedAt.toEpochMilliseconds() })
        }

    @Test
    fun `the book after the last finished one in a series is next, until it is started`() =
        deweyServer {
            val libId = newLibrary("lib")
            val series = newSeries("Dune", libId)
            val (one, two, three) =
                listOf("Dune", "Dune Messiah", "Children of Dune").mapIndexed { index, title ->
                    newBook(title, libId).also {
                        transaction { replaceBookSeries(it, mapOf(series to index + 1f)) }
                        newTrack(title, "/media/lib/$title.mp3", it, libId)
                    }
                }
            newBook("Unnumbered", libId, series = listOf(series))
            val token = bearer(login("admin"))
            val next = suspend { api.getNextInSeries(headers = token).body().map { it.title } }

            assertEquals(emptyList(), next())

            api.setBookFinished(one, libId, SetFinished(true), token)
            assertEquals(listOf("Dune Messiah"), next())

            api
                .setBookProgress(
                    two,
                    libId,
                    ProgressUpdate(at = Clock.System.now(), positionMs = 1_000, sessions = emptyList()),
                    token,
                )
            assertEquals(emptyList(), next(), "a started book is already in continue listening")

            api.setBookFinished(two, libId, SetFinished(true), token)
            assertEquals(listOf("Children of Dune"), next())

            api.setBookFinished(three, libId, SetFinished(true), token)
            assertEquals(emptyList(), next())
        }

    private fun addedAt(
        table: LibraryEntityTable,
        id: Uuid,
        epochMs: Long,
    ) = transaction {
        table.update({ table.id eq id }) { it[table.createdAt] = Instant.fromEpochMilliseconds(epochMs) }
    }
}
