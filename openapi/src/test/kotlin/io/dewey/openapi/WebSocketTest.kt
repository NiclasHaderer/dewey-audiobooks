package io.dewey.openapi

import io.dewey.openapi.ktor.Secured
import io.dewey.openapi.ktor.webSocket
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.resources.Resource
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.bearer
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.ktor.server.websocket.WebSockets
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

@Secured("reader")
@Resource("echo")
class Echo

class WebSocketTest {
    @Test
    fun `a socket is closed once its guard stops letting it through`() =
        testApplication {
            var allowed = true
            application {
                install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(Json) }
                install(Authentication) {
                    bearer("reader") { authenticate { UserIdPrincipal(it.token).takeIf { allowed } } }
                }
                openApi()
                routing {
                    webSocket<Echo, String, String> { incoming.collect { send(it) } }
                }
            }
            val client = createClient { install(ClientWebSockets) }

            val socket = client.webSocketSession("/echo") { headers.append("Authorization", "Bearer reader") }
            socket.send(Frame.Text("\"hello\""))
            assertEquals("\"hello\"", (socket.incoming.receive() as Frame.Text).readText())

            allowed = false
            socket.send(Frame.Text("\"again\""))

            val reason = withTimeout(5.seconds) { socket.closeReason.await() }
            assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, reason?.code)
        }
}
