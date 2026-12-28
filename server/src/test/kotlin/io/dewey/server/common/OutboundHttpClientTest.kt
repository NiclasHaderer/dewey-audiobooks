package io.dewey.server.common

import io.ktor.http.Url
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OutboundHttpClientTest {
    @Test
    fun `an IPv6 address that a NAT64 gateway connects to a private IPv4 address is refused`() {
        // 169.254.169.254, 10.0.0.1 and 127.0.0.1
        for (address in listOf("64:ff9b::a9fe:a9fe", "64:ff9b::a00:1", "64:ff9b::7f00:1")) {
            assertFailsWith<UnknownHostException>(address) { PublicDns().lookup(address) }
        }
        // 8.8.8.8
        assertEquals(1, PublicDns().lookup("64:ff9b::808:808").size)
    }

    @Test
    fun `a request without a usable answer says why`() =
        testApplication {
            externalServices {
                hosts("http://host.example") {
                    routing {
                        get("/loop") { call.respondRedirect("/loop") }
                        get("/invalid") { call.respondRedirect("http://host.example:port/") }
                        get("/large") { call.respondBytes(ByteArray(1024 * 1024 + 1)) }
                    }
                }
            }
            val http = OutboundHttpClient(client)

            val reasons =
                listOf("loop", "invalid", "large").associateWith { path ->
                    val url = Url("http://host.example/$path")
                    assertFailsWith<RequestFailed>(path) { http.get(url, limit = 1024 * 1024) }.message
                }

            assertEquals(
                mapOf<String, String?>(
                    "loop" to "redirects too many times",
                    "invalid" to "redirects to an invalid URL",
                    "large" to "answered with more than 1 MiB",
                ),
                reasons,
            )
        }
}
