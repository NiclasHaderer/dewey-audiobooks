package io.dewey.metadata

import com.sun.net.httpserver.HttpServer
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class MetadataHttpClientTest {
    private fun answering(
        body: ByteArray,
        block: suspend (Url) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(200, 0)
            // The client hangs up on an answer that is too large
            runCatching { exchange.responseBody.use { it.write(body) } }
        }
        server.start()
        try {
            runBlocking { block(Url("http://127.0.0.1:${server.address.port}/")) }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `an answer is read as UTF-8 unless it says otherwise`() =
        answering("Käthe".toByteArray()) { assertEquals("Käthe", MetadataHttpClient("test").fetch(it)) }

    @Test
    fun `an answer that is too large is given up on`() =
        answering(ByteArray(17 * 1024 * 1024) { ' '.code.toByte() }) {
            assertFailsWith<MetadataProviderUnavailableException> { MetadataHttpClient("test").fetch(it) }
        }

    @Test
    fun `summaries become text, however many brackets and spaces they have`() {
        assertEquals("One two\nthree", htmlToText("<p>One <b>two</b>  </p> <i>three</i>"))

        for (unit in listOf("<", " ", "<br ")) {
            val took = measureTime { htmlToText("a" + unit.repeat(100_000) + "a") }
            assertTrue(took < 2.seconds, "'$unit' took $took")
        }
    }

    @Test
    fun `the API key of a provider stays with its host when it redirects elsewhere`() {
        val keys = ConcurrentHashMap<String, String>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val port = server.address.port
        val redirects = mapOf("/away" to "http://localhost:$port/there", "/stay" to "http://127.0.0.1:$port/here")
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            keys[path] = exchange.requestHeaders.getFirst("X-API-Key") ?: "none"
            redirects[path]?.let { exchange.responseHeaders.add("Location", it) }
            exchange.sendResponseHeaders(if (path in redirects) 302 else 200, -1)
            exchange.close()
        }
        server.start()
        try {
            val client = MetadataHttpClient("test", credentials = headersOf("X-API-Key", "secret"))
            runBlocking { for (path in redirects.keys) client.fetch(Url("http://127.0.0.1:$port$path")) }
        } finally {
            server.stop(0)
        }

        assertEquals(
            mapOf("/away" to "secret", "/there" to "none", "/stay" to "secret", "/here" to "secret"),
            keys.toMap(),
        )
    }
}
