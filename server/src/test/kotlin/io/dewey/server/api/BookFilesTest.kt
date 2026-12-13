package io.dewey.server.api

import io.dewey.client.models.BookFile
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.registerWithAccess
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class BookFilesTest : DeweyTest() {
    @Test
    fun `admins see where the tracks of a book lie in track order`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            val bookId = newBook("Dune", libId)
            val second = newTrack("Part 2", "/media/books/dune/CD 2/Part 2.mp3", bookId, libId, trackNr = 2)
            val first = newTrack("Part 1", "/media/books/dune/CD 1/Part 1.mp3", bookId, libId, trackNr = 1)

            val files = api.listBookFiles(bookId, libId, bearer(login("admin"))).body()

            assertEquals(
                listOf(
                    BookFile(trackId = first, path = "/media/books/dune/CD 1/Part 1.mp3"),
                    BookFile(trackId = second, path = "/media/books/dune/CD 2/Part 2.mp3"),
                ),
                files,
            )
        }

    @Test
    fun `listeners do not see where the files lie`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            val bookId = newBook("Dune", libId)
            newTrack("Part 1", "/media/books/dune/Part 1.mp3", bookId, libId)
            val token = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READ_WRITE))

            assertEquals(HttpStatusCode.Forbidden, api.listBookFiles(bookId, libId, token).status)
        }
}
