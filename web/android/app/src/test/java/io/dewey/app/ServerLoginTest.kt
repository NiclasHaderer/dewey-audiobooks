package io.dewey.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ServerLoginTest {
    private val seen = mutableListOf<String?>()

    private val server =
        TestServer { head ->
            seen += head.login()
            (if (head.login() == "Bearer good") "200 OK" else "401 Unauthorized") to ByteArray(0)
        }

    @AfterEach
    fun stop() = server.close()

    private fun get(login: Login?): Int {
        val client = OkHttpClient.Builder().addInterceptor(ServerLogin { login }).build()
        return client.newCall(Request.Builder().url("${server.origin}/track").build()).execute().use { it.code }
    }

    @Test
    fun `sends the login to the server`() {
        assertEquals(200, get(Login(server.origin.toHttpUrl(), "good")))
        assertEquals(listOf<String?>("Bearer good"), seen)
    }

    @Test
    fun `sends no login to another server`() {
        assertEquals(401, get(Login("http://127.0.0.1:1".toHttpUrl(), "good")))
        assertEquals(listOf(null), seen)
    }

    @Test
    fun `sends no login when nobody is logged in`() {
        assertEquals(401, get(login = null))
        assertEquals(listOf(null), seen)
    }
}
