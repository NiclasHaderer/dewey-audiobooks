package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.registerWithAccess
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest : DeweyTest() {
    @Test
    fun `search finds books from the first typed character on`() =
        deweyServer {
            val libId = newLibrary("lib", folders = listOf("/media/books"))
            newBook("Alice's Adventures in Wonderland", libId)
            newBook("Through the Looking-Glass", libId)
            val token = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY))

            suspend fun titles(query: String) =
                api
                    .searchInAllLibraries(query = query, headers = token)
                    .body()
                    .books
                    .map { it.title }

            assertEquals(listOf("Alice's Adventures in Wonderland"), titles("a").take(1))
            assertEquals(listOf("Alice's Adventures in Wonderland"), titles("al"))
            assertEquals(listOf("Through the Looking-Glass"), titles("look"))
            assertEquals(emptyList(), titles(" "))
        }

    @Test
    fun `a search has a length limit`() =
        deweyServer {
            val admin = bearer(login("admin"))

            suspend fun search(length: Int) =
                api.searchInAllLibraries(query = "a".repeat(length), headers = admin).status

            assertEquals(HttpStatusCode.OK, search(100))
            assertEquals(HttpStatusCode.BadRequest, search(101))
        }
}
