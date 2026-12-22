package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.register
import io.dewey.server.registerWithAccess
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.io.path.absolutePathString
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AudioAccessTest : DeweyTest() {
    @Test
    fun `a track replaced by a link does not serve the file it leads to`() =
        deweyServer {
            val secret = dataDir.resolve("secret").also { it.writeText("secret") }
            val link = dataDir.resolve("1.mp3").createSymbolicLinkPointingTo(secret)
            val library = newLibrary("lib")
            val track = newTrack("t", link.absolutePathString(), newBook("Dune", library), library)
            val token = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READONLY))

            assertEquals(HttpStatusCode.NotFound, api.getAudioFile(track, token).status)
        }

    @Test
    fun `a forbidden track looks like an unknown one`() =
        deweyServer {
            val library = newLibrary("lib")
            val track = newTrack("t", "/media/lib/1.mp3", newBook("Dune", library), library)
            register("nobody")

            val answer = client.get("/api/stream/audio/$track") { bearerAuth(login("nobody")) }

            assertEquals(HttpStatusCode.NotFound, answer.status)
            assertContains(answer.bodyAsText(), "Track '$track' not found")
        }
}
