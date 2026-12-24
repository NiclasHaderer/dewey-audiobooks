package io.dewey.server.api

import io.dewey.client.models.BookUpdate
import io.dewey.client.models.DeweyLoginUser
import io.dewey.openapi.common.Patch
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.pngBytes
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import kotlinx.coroutines.withTimeout
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class RequestSizeTest : DeweyTest() {
    @Test
    fun `a login body has a size limit`() =
        deweyServer {
            val login = DeweyLoginUser(username = "admin", password = "a".repeat(2 * 1024 * 1024))
            assertEquals(HttpStatusCode.PayloadTooLarge, api.loginUser(login).status)
        }

    @Test
    fun `a body that does not announce its length has the same limit`() =
        deweyServer {
            val body = """{"username":"admin","password":"${"a".repeat(2 * 1024 * 1024)}"}"""
            val chunked =
                object : OutgoingContent.ReadChannelContent() {
                    override val contentType = ContentType.Application.Json

                    override fun readFrom() = ByteReadChannel(body)
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, client.post("/api/auth/login") { setBody(chunked) }.status)
        }

    @Test
    fun `the largest cover still fits`() =
        deweyServer {
            val library = newLibrary("lib")
            val book = newBook("Dune", library)
            val image = pngBytes(*ByteArray(16 * 1024 * 1024 - 16))
            val cover = "data:image/png;base64," + Base64.getEncoder().encodeToString(image)

            val response = api.updateBook(book, library, BookUpdate(cover = Patch.Set(cover)), bearer(login("admin")))

            assertEquals(HttpStatusCode.OK, response.status)
        }

    @Test
    fun `a websocket message has a size limit`() =
        deweyServer {
            val token = login("admin")
            val session =
                createClient { install(WebSockets) }
                    .webSocketSession("/api/events") { header(HttpHeaders.Authorization, "Bearer $token") }

            session.send(Frame.Text("a".repeat(2 * 1024 * 1024)))

            val reason = withTimeout(5.seconds) { session.closeReason.await() }
            assertEquals(CloseReason.Codes.TOO_BIG, reason?.knownReason)
        }
}
