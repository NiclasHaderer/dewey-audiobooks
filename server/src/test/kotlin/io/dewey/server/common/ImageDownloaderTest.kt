package io.dewey.server.common

import com.sun.net.httpserver.HttpServer
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.pngBytes
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.jupiter.api.Tag
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ImageDownloaderTest {
    private val downloader = ImageDownloader()

    private fun download(source: String?) = runBlocking { downloader.download(source) }

    private fun dataUrl(bytes: ByteArray) = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)

    @Test
    fun `a null source downloads nothing`() {
        assertNull(download(null))
    }

    @Test
    fun `a base64 data url is decoded`() {
        val bytes = pngBytes(1, 2, 3, 4)
        assertContentEquals(bytes, download(dataUrl(bytes)))
    }

    @Test
    fun `a data url that is not an image is rejected`() {
        // An svg would run its scripts against our own origin once somebody opened the image url directly
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
        assertFailsWith<ErrorResponse> { download(dataUrl(svg.toByteArray())) }
        assertFailsWith<ErrorResponse> { download(dataUrl("<html>hi</html>".toByteArray())) }
        assertFailsWith<ErrorResponse> { download(dataUrl(byteArrayOf(1, 2, 3, 4))) }
    }

    @Test
    fun `a data url that is not base64 is rejected`() {
        assertFailsWith<ErrorResponse> { download("data:image/svg+xml,<svg/>") }
        assertFailsWith<ErrorResponse> { download("data:image/png;base64,not valid base64!") }
    }

    @Test
    fun `an oversized data url is rejected before it is decoded`() {
        val huge = "data:image/png;base64," + "A".repeat(32 * 1024 * 1024)
        assertFailsWith<ErrorResponse> { download(huge) }
    }

    @Test
    fun `non http schemes are rejected`() {
        assertFailsWith<ErrorResponse> { download("file:///etc/passwd") }
        assertFailsWith<ErrorResponse> { download("ftp://example.com/cover.png") }
        assertFailsWith<ErrorResponse> { download("jar:file:///tmp/x.jar!/cover.png") }
        assertFailsWith<ErrorResponse> { download("/etc/passwd") }
    }

    @Test
    fun `loopback and private addresses are rejected`() {
        listOf(
            "http://127.0.0.1/cover.png",
            "http://localhost:8080/cover.png",
            "http://[::1]/cover.png",
            "http://10.0.0.5/cover.png",
            "http://192.168.1.1/cover.png",
            "http://172.16.0.1/cover.png",
            // The cloud metadata endpoint, the classic target of this attack
            "http://169.254.169.254/latest/meta-data/",
            "http://[fd00::1]/cover.png",
            "http://0.0.0.0/cover.png",
        ).forEach { url ->
            assertFailsWith<ErrorResponse>("$url must be rejected") { download(url) }
        }
    }

    @Test
    fun `a host that turns to a private address after it was checked is never reached`() {
        var requests = 0
        val internal =
            HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
                createContext("/") { exchange ->
                    requests++
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use { it.write(pngBytes(1)) }
                }
                start()
            }
        // Reserved for documentation, so nothing answers there
        val answers = ArrayDeque(listOf(InetAddress.getByName("3fff::1")))
        val dns = PublicDns { listOf(answers.removeFirstOrNull() ?: InetAddress.getLoopbackAddress()) }
        val rebound = ImageDownloader(outboundHttpClient(dns))
        try {
            repeat(2) {
                assertFails {
                    runBlocking {
                        withTimeout(1.seconds) {
                            rebound.download("http://rebind.example:${internal.address.port}/cover.png")
                        }
                    }
                }
            }
            assertEquals(0, requests)
        } finally {
            internal.stop(0)
        }
    }

    @Test
    fun `a host that fails or takes too long is rejected`() {
        val slowBody =
            object : ForwardingSource(Buffer()) {
                override fun read(
                    sink: Buffer,
                    byteCount: Long,
                ): Long {
                    Thread.sleep(1_000)
                    return -1
                }
            }
        val hosts =
            listOf<(Interceptor.Chain) -> Response>(
                { throw ConnectException("refused") },
                { chain ->
                    Thread.sleep(1_000)
                    throw IOException("${chain.request().url} was waited for")
                },
                { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(slowBody.buffer().asResponseBody())
                        .build()
                },
            )
        for (answer in hosts) {
            val client =
                outboundHttpClient(PublicDns { listOf(InetAddress.getByName("8.8.8.8")) }) {
                    install(HttpTimeout) { requestTimeoutMillis = 200 }
                    engine { addInterceptor(answer) }
                }
            val failure =
                assertFailsWith<ErrorResponse> {
                    runBlocking { ImageDownloader(client).download("http://slow.example/cover.png") }
                }
            assertEquals("Image URL could not be reached or did not answer in time", failure.error)
        }
    }

    @Test
    fun `redirects are followed, but not forever and only to http`() {
        val image = pngBytes(1, 2, 3)
        val redirects =
            mapOf(
                "/moved" to "https://cdn.example/cover.png",
                "/loop" to "/loop",
                "/ftp" to "ftp://cdn.example/cover.png",
                "/file" to "file:///etc/passwd",
                "/downgrade" to "http://cdn.example/cover.png",
            )
        val client =
            outboundHttpClient(PublicDns { listOf(InetAddress.getByName("8.8.8.8")) }) {
                engine {
                    addInterceptor { chain ->
                        val location = redirects[chain.request().url.encodedPath]
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(if (location == null) 200 else 302)
                            .message("")
                            .apply { if (location != null) header("Location", location) }
                            .body(image.toResponseBody())
                            .build()
                    }
                }
            }

        fun download(url: String) = runBlocking { ImageDownloader(client).download(url) }

        assertContentEquals(image, download("https://covers.example/moved"))
        assertFailsWith<ErrorResponse> { download("https://covers.example/downgrade") }
        for (path in listOf("/loop", "/ftp", "/file")) {
            assertFailsWith<ErrorResponse>(path) { download("http://covers.example$path") }
        }
    }

    @Test
    fun `a host that does not resolve is rejected`() {
        assertFailsWith<ErrorResponse> { download("http://nothing.invalid/cover.png") }
    }

    @Tag("live")
    @Test
    fun `cover urls of the metadata agents are downloadable`() {
        listOf(
            "https://m.media-amazon.com/images/I/41rrXYM-wHL._SL500_.jpg",
            // OverDrive puts braces in its paths, which are not legal in a URI and have to be escaped
            "https://img1.od-cdn.com/ImageType-150/3450-1/{5F39B28A-C85F-4679-A65E-E2087CF874D8}IMG150.JPG",
            // audiobookdb serves the bytes from a path whose last segment carries a colon
            "https://cdn.audiobookdb.org/" +
                "ec1e0d1a4ebb4193802a63d5c6319447089494beb549e4a86a1a325cf78d0e17/source.jpg:book",
        ).forEach { url ->
            assertTrue(download(url)!!.isNotEmpty(), "$url downloaded nothing")
        }
    }
}
