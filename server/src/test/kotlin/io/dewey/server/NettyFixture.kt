package io.dewey.server

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

class Live(
    val port: Int,
) {
    private val http: HttpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()

    fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
    ): HttpRequest =
        HttpRequest
            .newBuilder(URI("http://127.0.0.1:$port$path"))
            .method(
                method,
                body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody(),
            ).header("Content-Type", "application/json")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()

    fun send(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
    ): HttpResponse<String> = http.send(request(method, path, body, token), HttpResponse.BodyHandlers.ofString())

    fun sendAsync(request: HttpRequest) = http.sendAsync(request, HttpResponse.BodyHandlers.ofString())

    fun register(
        name: String,
        password: String = "hunter22",
    ) = check(send("POST", "/api/auth/register", """{"username":"$name","password":"$password"}""").statusCode() == 201)

    fun login(
        name: String,
        password: String = "hunter22",
    ): String? =
        send("POST", "/api/auth/login", """{"username":"$name","password":"$password"}""")
            .takeIf { it.statusCode() == 200 }
            ?.body()
            ?.let { Regex("\"accessToken\"\\s*:\\s*\"([^\"]+)").find(it)!!.groupValues[1] }

    fun me(token: String): String = send("GET", "/api/auth/user/current", token = token).body()

    fun id(token: String): String = Regex("\"id\"\\s*:\\s*\"([^\"]+)").find(me(token))!!.groupValues[1]

    /** Sends the headers and all but the last byte of the body, then keeps the request open. */
    fun park(
        method: String,
        path: String,
        body: String,
        token: String,
    ): Parked {
        val socket = Socket("127.0.0.1", port)
        val head =
            "$method $path HTTP/1.1\r\nHost: x\r\nContent-Type: application/json\r\nAuthorization: Bearer $token\r\n" +
                "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write((head + body.dropLast(1)).toByteArray())
            flush()
        }
        // The guard has to see the headers before the test takes the rights away
        Thread.sleep(300)
        return Parked(socket, body.last())
    }

    class Parked(
        private val socket: Socket,
        private val last: Char,
    ) {
        fun finish(): String {
            socket.getOutputStream().apply {
                write(last.code)
                flush()
            }
            return socket
                .getInputStream()
                .readAllBytes()
                .decodeToString()
                .lineSequence()
                .first()
        }
    }
}

fun live(block: Live.() -> Unit) {
    val server =
        embeddedServer(Netty, port = 0, host = "127.0.0.1") {
            plugins()
            routing()
        }.start()
    try {
        Live(
            runBlocking {
                server.engine
                    .resolvedConnectors()
                    .first()
                    .port
            },
        ).block()
    } finally {
        server.stop(0, 500)
    }
}
