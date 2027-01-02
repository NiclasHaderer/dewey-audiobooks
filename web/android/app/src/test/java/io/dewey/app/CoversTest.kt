package io.dewey.app

import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class CoversTest {
    @TempDir
    lateinit var folder: File

    private val cover = ByteArray(100_000) { it.toByte() }

    private val logins = CopyOnWriteArrayList<String?>()

    private val server =
        TestServer { head ->
            logins += head.login()
            if ("/images/1" in head.first()) {
                "200 OK\r\nCache-Control: private, max-age=1000, immutable" to cover
            } else {
                "404 Not Found" to ByteArray(0)
            }
        }

    private val url = "${server.origin}/api/stream/images/1?size=SMALL"

    private val client by lazy {
        OkHttpClient
            .Builder()
            .cache(Cache(folder, 1_000_000))
            .addInterceptor(ServerLogin { Login(server.origin.toHttpUrl(), "good") })
            .build()
    }

    @AfterEach
    fun stop() = server.close()

    @Test
    fun `only the covers of the server are loaded by the app`() {
        val login = Login("https://dewey.test".toHttpUrl(), "good")

        assertTrue(isCover("https://dewey.test/api/stream/images/1?size=SMALL") { login })
        assertFalse(isCover("https://dewey.test/api/books") { login })
        assertFalse(isCover("https://other.test/api/stream/images/1") { login })
        assertFalse(isCover("https://dewey.test/api/stream/images/1") { null })
    }

    @Test
    fun `a cover is loaded with the login once it is read`() {
        val stream = CoverStream(client, url)
        assertEquals(emptyList<String?>(), logins)

        assertEquals(cover.size, stream.available())
        assertArrayEquals(cover, stream.use { it.readBytes() })
        assertEquals(listOf<String?>("Bearer good"), logins)
    }

    @Test
    fun `a kept cover does not need the server`() {
        CoverStream(client, url).use { it.readBytes() }
        server.close()

        assertArrayEquals(cover, CoverStream(client, url).use { it.readBytes() })
    }

    @Test
    fun `a missing cover is an error`() {
        val missing = "${server.origin}/api/stream/images/2"
        assertThrows(IOException::class.java) { CoverStream(client, missing).use { it.readBytes() } }
    }
}
