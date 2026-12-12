package io.dewey.server.api

import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.config.DeweyConfig
import io.dewey.server.deweyServer
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

class WebTest : DeweyTest() {
    override fun configure(dataDir: Path): DeweyConfig {
        val webDir = dataDir.resolve("web")
        webDir.resolve("assets").createDirectories()
        webDir.resolve("index.html").writeText("<html>app</html>")
        webDir.resolve("assets/index-abc123.js").writeText("console.log('app')")
        return DeweyConfig(dataDir = dataDir, webDir = webDir)
    }

    @Test
    fun `the root serves the app`() =
        deweyServer {
            val response = client.get("/")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("<html>app</html>", response.bodyAsText())
            assertEquals("no-cache", response.headers[HttpHeaders.CacheControl])
        }

    @Test
    fun `a client-side route serves the app`() =
        deweyServer {
            val response = client.get("/books/some-book")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("<html>app</html>", response.bodyAsText())
        }

    @Test
    fun `hashed assets are cached for good`() =
        deweyServer {
            val response = client.get("/assets/index-abc123.js")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("console.log('app')", response.bodyAsText())
            assertEquals("max-age=${365.days.inWholeSeconds}, public", response.headers[HttpHeaders.CacheControl])
        }

    @Test
    fun `an unknown api path stays a 404`() =
        deweyServer {
            assertEquals(HttpStatusCode.NotFound, client.get("/api/does-not-exist").status)
        }

    @Test
    fun `api routes still answer`() =
        deweyServer {
            assertEquals(HttpStatusCode.OK, api.getApiVersion().status)
        }
}
