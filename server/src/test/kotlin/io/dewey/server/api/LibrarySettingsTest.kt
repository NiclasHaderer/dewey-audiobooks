package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.PartialUpdateLibrary
import io.dewey.openapi.common.Patch
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newLibrary
import io.dewey.server.register
import io.dewey.server.registerWithAccess
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals

class LibrarySettingsTest : DeweyTest() {
    @Test
    fun `only an admin changes a library`() =
        deweyServer {
            val libId = newLibrary("lib")
            val writer = bearer(registerWithAccess("writer", libId, LibraryPermissionLevel.READ_WRITE))
            val rename = PartialUpdateLibrary(name = Patch.Set("Renamed"))

            assertEquals(HttpStatusCode.Forbidden, api.updateLibrary(libId, rename, writer).status)
            assertEquals(HttpStatusCode.Forbidden, api.deleteLibrary(libId, writer).status)
            assertEquals(HttpStatusCode.OK, api.updateLibrary(libId, rename, bearer(login("admin"))).status)
        }

    @Test
    fun `listeners do not see where a library lies on the server`() =
        deweyServer {
            val library = newLibrary("lib", folders = listOf("/srv/books"))
            val listener = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READ_WRITE))
            val admin = bearer(login("admin"))

            assertEquals(emptyList(), api.getLibrary(library, listener).body().folders)
            assertEquals(listOf(emptyList<String>()), api.listLibraries(listener).body().map { it.folders })
            assertEquals(listOf("/srv/books"), api.getLibrary(library, admin).body().folders)
        }

    @Test
    fun `who is not an admin is refused before the library is looked at`() =
        deweyServer {
            register("nobody")

            val answer =
                client.post("/api/libraries") {
                    bearerAuth(login("nobody"))
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }

            assertEquals(HttpStatusCode.Forbidden, answer.status)
        }
}
