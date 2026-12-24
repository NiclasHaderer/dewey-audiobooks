package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.common.extensions.canonical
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
import kotlin.io.path.createDirectory
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AudioAccessTest : DeweyTest() {
    @Test
    fun `a track is not served once it or a folder above it has become a link`() =
        deweyServer {
            val outside = dataDir.resolve("outside").createDirectory()
            outside.resolve("1.mp3").writeText("secret")
            val linkedFile = dataDir.resolve("1.mp3").createSymbolicLinkPointingTo(outside.resolve("1.mp3"))
            val inLinkedFolder = dataDir.resolve("album").createSymbolicLinkPointingTo(outside).resolve("1.mp3")
            val library = newLibrary("lib")
            val book = newBook("Dune", library)
            val token = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READONLY))

            for (path in listOf(linkedFile, inLinkedFolder)) {
                val scannedAs = dataDir.canonical().resolve(dataDir.relativize(path)).toString()
                assertEquals(
                    HttpStatusCode.NotFound,
                    api.getAudioFile(newTrack("t", scannedAs, book, library), token).status,
                    scannedAs,
                )
            }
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
