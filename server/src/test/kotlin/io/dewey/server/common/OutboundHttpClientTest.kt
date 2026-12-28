package io.dewey.server.common

import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.http.withCharset
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OutboundHttpClientTest {
    @Test
    fun `an IPv6 address that leads to a private IPv4 address is refused`() {
        // 169.254.169.254, 10.0.0.1 and 127.0.0.1
        for (address in listOf("64:ff9b::a9fe:a9fe", "64:ff9b::a00:1", "64:ff9b::7f00:1")) {
            assertFailsWith<UnknownHostException>(address) { PublicDns().lookup(address) }
        }
        for (address in listOf("64:ff9b:1::a00:1", "2002:a00:1::")) {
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

    @Test
    fun `a host that turns to a private address after it was checked is refused`() {
        val answers = ArrayDeque(listOf("8.8.8.8", "127.0.0.1"))
        val dns = PublicDns { listOf(InetAddress.getByName(answers.removeFirst())) }

        val failure =
            assertFailsWith<RequestFailed> {
                runBlocking { OutboundHttpClient(publicHttpClient(dns)).get(Url("http://rebind.example/"), limit = 1) }
            }

        assertEquals("host has no public address", failure.message)
        assertTrue(answers.isEmpty(), "the connection did not look the host up through PublicDns")
    }

    @Test
    fun `an answer is read as UTF-8 unless it says otherwise`() =
        testApplication {
            externalServices {
                hosts("http://host.example") {
                    routing {
                        get("/utf8") { call.respondBytes("Käthe".toByteArray()) }
                        get("/latin1") {
                            val type = ContentType.Text.Plain.withCharset(Charsets.ISO_8859_1)
                            call.respondBytes("Käthe".toByteArray(Charsets.ISO_8859_1), type)
                        }
                    }
                }
            }
            val http = OutboundHttpClient(client)

            for (path in listOf("utf8", "latin1")) {
                assertEquals("Käthe", http.get(Url("http://host.example/$path"), limit = 100).text(), path)
            }
        }

    @Test
    fun `credentials stay with their host when it redirects elsewhere`() =
        testApplication {
            val keys = ConcurrentHashMap<String, String>()
            val redirects = mapOf("/away" to "http://elsewhere.example/there", "/stay" to "http://host.example/here")
            externalServices {
                hosts("http://host.example", "http://elsewhere.example") {
                    routing {
                        get("{path...}") {
                            val path = call.request.path()
                            keys[path] = call.request.header("X-API-Key") ?: "none"
                            redirects[path]?.let { call.respondRedirect(it) } ?: call.respondBytes(ByteArray(0))
                        }
                    }
                }
            }
            val http = OutboundHttpClient(client)

            for (path in redirects.keys) {
                http.get(Url("http://host.example$path"), limit = 1, credentials = headersOf("X-API-Key", "secret"))
            }

            assertEquals(
                mapOf("/away" to "secret", "/there" to "none", "/stay" to "secret", "/here" to "secret"),
                keys.toMap(),
            )
        }

    @Test
    fun `a caller whose own client hung up is cancelled instead of told that the request failed`() =
        testApplication {
            val requested = CompletableDeferred<Unit>()
            externalServices {
                hosts("http://host.example") {
                    routing {
                        get("/") {
                            requested.complete(Unit)
                            awaitCancellation()
                        }
                    }
                }
            }
            val http = OutboundHttpClient(client)
            val failure = CompletableDeferred<Throwable?>()

            val caller =
                CoroutineScope(Dispatchers.Default).launch {
                    failure.complete(runCatching { http.get(Url("http://host.example/"), limit = 1) }.exceptionOrNull())
                }
            requested.await()
            // Ktor cancels a call this way when its client closes the connection
            caller.cancel(CancellationException("Client disconnected", IOException("Connection closed")))

            assertIs<CancellationException>(failure.await())
        }
}
