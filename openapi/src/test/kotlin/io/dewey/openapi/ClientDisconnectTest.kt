package io.dewey.openapi

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.dewey.openapi.ktor.errors.configureStatusPages
import io.dewey.openapi.serializion.kotlin.OpenApiJson
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.slf4j.LoggerFactory
import java.net.Socket
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ClientDisconnectTest {
    private val server =
        embeddedServer(Netty, port = 0) {
            install(ContentNegotiation) { json(OpenApiJson) }
            configureStatusPages()
            routing {
                get("/slow") {
                    delay(10.seconds)
                    call.respondText("too late")
                }
                get("/timeout") { withTimeout(10.milliseconds) { delay(10.seconds) } }
            }
        }
    private val logger = LoggerFactory.getLogger("io.dewey.openapi.ktor.errors") as Logger
    private val logs = ListAppender<ILoggingEvent>()
    private var port = 0

    @BeforeTest
    fun start() {
        logger.level = Level.DEBUG
        logger.addAppender(logs)
        logs.start()
        server.start(wait = false)
        port = runBlocking {
            server.engine
                .resolvedConnectors()
                .first()
                .port
        }
    }

    @AfterTest
    fun stop() {
        server.stop(0, 1000)
        logger.detachAppender(logs)
    }

    private fun Socket.get(path: String) =
        getOutputStream().apply {
            write("GET $path HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray())
            flush()
        }

    private fun awaitLog(predicate: (ILoggingEvent) -> Boolean): ILoggingEvent {
        repeat(100) {
            synchronized(logs.list) { logs.list.firstOrNull(predicate) }?.let { return it }
            Thread.sleep(50)
        }
        fail("No such log event, got ${logs.list.map { "${it.level} ${it.formattedMessage}" }}")
    }

    @Test
    fun `a client hanging up before the body is not a server error`() {
        Socket("localhost", port).use {
            it.get("/slow")
            Thread.sleep(200)
        }

        awaitLog { it.level == Level.DEBUG && it.formattedMessage.startsWith("Client closed the connection") }
        assertEquals(emptyList(), logs.list.filter { it.level == Level.ERROR }.map { it.formattedMessage })
    }

    @Test
    fun `a timeout on the server is a server error`() {
        val response = Socket("localhost", port).use {
            it.get("/timeout")
            it.getInputStream().bufferedReader().readText()
        }

        assertTrue(response.startsWith("HTTP/1.1 500"), response)
        awaitLog { it.level == Level.ERROR }
    }
}
