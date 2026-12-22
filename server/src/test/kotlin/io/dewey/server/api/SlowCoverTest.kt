package io.dewey.server.api

import io.dewey.server.DeweyTest
import io.dewey.server.common.ImageDownloader
import io.dewey.server.live
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import kotlinx.coroutines.delay
import org.koin.dsl.module
import org.koin.mp.KoinPlatform.getKoin
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class SlowCoverTest : DeweyTest() {
    private val slowHost =
        HttpClient {
            install(
                createClientPlugin("slow") {
                    on(Send) {
                        delay(3.seconds)
                        throw IOException("gave up")
                    }
                },
            )
        }

    @Test
    fun `waiting for a slow cover host does not hold up other requests`() {
        getKoin().loadModules(listOf(module { single { ImageDownloader(slowHost) } }))
        live {
            register("admin")
            val admin = login("admin")!!
            val library = newLibrary("lib")
            val path = "/api/libraries/$library/books/${newBook("Dune", library)}"
            send("POST", "/api/ping")

            val patch = request("PATCH", path, """{"cover":"http://8.8.8.8/x.png"}""", admin)
            val downloads = List(Runtime.getRuntime().availableProcessors() * 2) { sendAsync(patch) }
            Thread.sleep(500)
            val ping = measureTime { assertEquals(204, send("POST", "/api/ping").statusCode()) }

            assertTrue(downloads.none { it.isDone }, "the downloads were over before the ping, so this shows nothing")
            assertTrue(ping < 1.seconds, "the ping took $ping")
            downloads.forEach { it.join() }
        }
    }
}
