package io.dewey.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class ServerLoginTest {
    private val seen = mutableListOf<String?>()

    private val socket = ServerSocket(0, 0, InetAddress.getLoopbackAddress())

    private val origin = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    socket.accept().use { connection ->
                        val head =
                            connection.getInputStream().bufferedReader().let { reader ->
                                generateSequence(reader::readLine).takeWhile { it.isNotEmpty() }.toList()
                            }
                        val login = head.firstOrNull { it.startsWith("Authorization: ") }?.substringAfter(": ")
                        seen += login
                        val status = if (login == "Bearer good") "200 OK" else "401 Unauthorized"
                        connection
                            .getOutputStream()
                            .write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }
    }

    @AfterEach
    fun stop() = socket.close()

    private fun get(
        server: String = origin,
        token: String?,
        renewed: String? = null,
    ): Int {
        val login = ServerLogin({ server.toHttpUrl() }, { token }, { renewed })
        val client = OkHttpClient
            .Builder()
            .addInterceptor(login)
            .authenticator(login)
            .build()
        return client.newCall(Request.Builder().url("$origin/track").build()).execute().use { it.code }
    }

    @Test
    fun `sends the login to the server`() {
        assertEquals(200, get(token = "good"))
        assertEquals(listOf<String?>("Bearer good"), seen)
    }

    @Test
    fun `sends no login to another server`() {
        assertEquals(401, get(server = "http://127.0.0.1:1", token = "good", renewed = "good"))
        assertEquals(listOf(null), seen)
    }

    @Test
    fun `renews a refused login and sends the request again`() {
        assertEquals(200, get(token = "old", renewed = "good"))
        assertEquals(listOf<String?>("Bearer old", "Bearer good"), seen)
    }

    @Test
    fun `gives up when the renewed login is refused too`() {
        assertEquals(401, get(token = "old", renewed = "bad"))
        assertEquals(listOf<String?>("Bearer old", "Bearer bad"), seen)
    }

    @Test
    fun `gives up when the session is over`() {
        assertEquals(401, get(token = "old"))
        assertEquals(listOf<String?>("Bearer old"), seen)
    }
}
