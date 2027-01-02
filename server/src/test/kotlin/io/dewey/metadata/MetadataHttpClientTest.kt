package io.dewey.metadata

import io.dewey.server.common.OutboundHttpClient
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class MetadataHttpClientTest {
    @Test
    fun `a failed request means that the provider is unavailable`() {
        val failure =
            assertFailsWith<MetadataProviderUnavailableException> {
                runBlocking { MetadataHttpClient("Audible").fetch(Url("http://127.0.0.1/")) { it } }
            }

        assertEquals("Audible request to http://127.0.0.1/ failed: host has no public address", failure.message)
    }

    @Test
    fun `a host that refuses requests is left alone, and others are not`() =
        testApplication {
            val refused = AtomicInteger()
            externalServices {
                hosts("http://busy.example") {
                    routing {
                        get("/") {
                            refused.incrementAndGet()
                            call.response.header(HttpHeaders.RetryAfter, 120)
                            call.respond(HttpStatusCode.TooManyRequests)
                        }
                    }
                }
                hosts("http://other.example") { routing { get("/") { call.respondText("book") } } }
            }
            val http = MetadataHttpClient("Audible", http = OutboundHttpClient(client))

            val waits =
                List(2) {
                    assertFailsWith<MetadataProviderUnavailableException> {
                        http.fetch(Url("http://busy.example/")) { it }
                    }.retryAfter!!
                }

            assertEquals(120.seconds, waits.first())
            assertTrue(waits.last() in 60.seconds..120.seconds, "waits ${waits.last()}")
            assertEquals("book", http.fetch(Url("http://other.example/")) { it })
            assertEquals(1, refused.get())
        }
}
