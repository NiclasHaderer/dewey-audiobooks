package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.ProgressUpdate
import io.dewey.client.models.SetFinished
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
import kotlin.time.Instant
import kotlin.uuid.Uuid

class HomeTest : DeweyTest() {
    @Test
    fun `recently added things come from every readable library, newest first`() =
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

            val home = api.getHome(headers = bearer(login("listener"))).body()

            assertEquals(listOf("New", "Old"), home.recentBooks.map { it.title })
            assertEquals(listOf("New Series"), home.recentSeries.map { it.title })
            assertEquals(listOf("Old Author"), home.recentAuthors.map { it.name })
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
            val next = suspend {
                api
                    .getHome(headers = token)
                    .body()
                    .nextInSeries
                    .map { it.title }
            }

            assertEquals(emptyList(), next())

            api.setBookFinished(one, libId, SetFinished(true), token)
            assertEquals(listOf("Dune Messiah"), next())

            api.setBookProgress(two, libId, ProgressUpdate(1_000), token)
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
