package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.SetRating
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.registerWithAccess
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RatingTest : DeweyTest() {
    @Test
    fun `a rating belongs to the user who gave it and leaves the provider rating alone`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            val bookId = newBook("Dune", libId)
            transaction { BookTable.update({ BookTable.id eq bookId }) { it[providerRating] = 4.2f } }
            val admin = bearer(login("admin"))
            val listener = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY))

            assertEquals(HttpStatusCode.NoContent, api.setBookRating(bookId, libId, SetRating(3.5f), listener).status)

            val own = api.getBook(bookId, libId, listener).body()
            assertEquals(3.5f, own.userRating)
            assertEquals(4.2f, own.providerRating)
            assertNull(api.getBook(bookId, libId, admin).body().userRating, "others must not see the rating")
            assertEquals(
                3.5f,
                api
                    .listBooks(libId, headers = listener)
                    .body()
                    .items
                    .single()
                    .userRating,
            )
        }

    @Test
    fun `null clears the rating`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            val bookId = newBook("Dune", libId)
            val token = bearer(login("admin"))

            api.setBookRating(bookId, libId, SetRating(5f), token)
            assertEquals(HttpStatusCode.NoContent, api.setBookRating(bookId, libId, SetRating(null), token).status)

            assertNull(api.getBook(bookId, libId, token).body().userRating)
        }

    @Test
    fun `only half steps from half a star to five are accepted`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            val bookId = newBook("Dune", libId)
            val token = bearer(login("admin"))

            for (invalid in listOf(0f, 5.5f, 3.3f, -1f)) {
                assertEquals(
                    HttpStatusCode.BadRequest,
                    api.setBookRating(bookId, libId, SetRating(invalid), token).status,
                    "$invalid must be rejected",
                )
            }
            assertNull(api.getBook(bookId, libId, token).body().userRating)
        }
}
