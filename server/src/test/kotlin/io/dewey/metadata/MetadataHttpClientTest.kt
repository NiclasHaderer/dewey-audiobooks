package io.dewey.metadata

import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class MetadataHttpClientTest {
    private fun ApplicationTestBuilder.answering(answer: suspend RoutingContext.() -> Unit) =
        externalServices {
            hosts("http://provider.example", "http://elsewhere.example") {
                routing { get("{path...}") { answer() } }
            }
        }

    @Test
    fun `an answer is read as UTF-8 unless it says otherwise`() =
        testApplication {
            answering { call.respondBytes("Käthe".toByteArray()) }

            assertEquals("Käthe", MetadataHttpClient("test", client = client).fetch(Url("http://provider.example/")))
        }

    @Test
    fun `an answer that is too large is given up on`() =
        testApplication {
            answering { call.respondBytes(ByteArray(17 * 1024 * 1024) { ' '.code.toByte() }) }

            assertFailsWith<MetadataProviderUnavailableException> {
                MetadataHttpClient("test", client = client).fetch(Url("http://provider.example/"))
            }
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
    fun `the API key of a provider stays with its host when it redirects elsewhere`() =
        testApplication {
            val keys = ConcurrentHashMap<String, String>()
            val redirects =
                mapOf("/away" to "http://elsewhere.example/there", "/stay" to "http://provider.example/here")
            answering {
                val path = call.request.path()
                keys[path] = call.request.header("X-API-Key") ?: "none"
                redirects[path]?.let { call.respondRedirect(it) } ?: call.respondBytes(ByteArray(0))
            }

            val metadata = MetadataHttpClient("test", credentials = headersOf("X-API-Key", "secret"), client = client)
            for (path in redirects.keys) metadata.fetch(Url("http://provider.example$path"))

            assertEquals(
                mapOf("/away" to "secret", "/there" to "none", "/stay" to "secret", "/here" to "secret"),
                keys.toMap(),
            )
        }
}
