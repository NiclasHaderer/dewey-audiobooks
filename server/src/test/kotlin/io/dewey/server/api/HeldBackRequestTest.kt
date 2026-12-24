package io.dewey.server.api

import io.dewey.client.models.DeweyModifyPermissions
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.UpdateUserPermissions
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.register
import io.dewey.server.registerWithAccess
import io.dewey.server.revoke
import io.dewey.server.userId
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

class HeldBackRequestTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.setAdmin(
        username: String,
        isAdmin: Boolean,
    ) {
        val permissions = DeweyModifyPermissions(UpdateUserPermissions(isAdmin = isAdmin, libraries = emptyList()))
        assertEquals(
            HttpStatusCode.OK,
            api.updatePermissions(userId(username), permissions, bearer(login("admin"))).status,
        )
    }

    /** Runs [meanwhile] after the server has the headers, but before it has the whole body. */
    private suspend fun ApplicationTestBuilder.sendHeldBack(
        method: HttpMethod,
        path: String,
        body: String,
        token: String,
        meanwhile: suspend () -> Unit,
    ): HttpStatusCode =
        client
            .request(path) {
                this.method = method
                bearerAuth(token)
                setBody(
                    object : OutgoingContent.WriteChannelContent() {
                        override val contentType = ContentType.Application.Json

                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            channel.writeStringUtf8(body.dropLast(1))
                            channel.flush()
                            // On a real clock, because the guard has to see the headers first
                            withContext(Dispatchers.IO) { delay(300.milliseconds) }
                            meanwhile()
                            channel.writeStringUtf8(body.takeLast(1))
                        }
                    },
                )
            }.status

    @Test
    fun `a demoted admin cannot make itself admin again`() =
        deweyServer {
            register("mallory")
            setAdmin("mallory", true)
            val path = "/api/auth/user/${userId("mallory")}/permissions"
            val asAdmin = """{"permissions":{"isAdmin":true,"libraries":[]}}"""

            val status =
                sendHeldBack(HttpMethod.Put, path, asAdmin, login("mallory")) { setAdmin("mallory", false) }

            assertEquals(HttpStatusCode.Unauthorized, status)
        }

    @Test
    fun `a demoted admin cannot reset another user's password`() =
        deweyServer {
            register("mallory")
            setAdmin("mallory", true)
            val path = "/api/auth/user/${userId("admin")}/password"
            val reset = """{"currentPassword":"","newPassword":"owned by mallory"}"""

            val status = sendHeldBack(HttpMethod.Post, path, reset, login("mallory")) { setAdmin("mallory", false) }

            assertEquals(HttpStatusCode.Forbidden, status)
        }

    @Test
    fun `a member who lost access by now cannot finish a write`() =
        deweyServer {
            val library = newLibrary("lib")
            val path = "/api/libraries/$library/books/${newBook("Dune", library)}"
            val member = registerWithAccess("member", library, LibraryPermissionLevel.READ_WRITE)

            val status =
                sendHeldBack(HttpMethod.Patch, path, """{"title":"Defaced"}""", member) { revoke("member", library) }

            assertEquals(HttpStatusCode.NotFound, status)
        }
}
