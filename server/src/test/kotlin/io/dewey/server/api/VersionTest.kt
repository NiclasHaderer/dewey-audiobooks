package io.dewey.server.api

import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.config.DeweyConfig
import io.dewey.server.deweyServer
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class VersionTest : DeweyTest() {
    override fun configure(dataDir: Path) = DeweyConfig(dataDir = dataDir, release = "v1.2.3")

    @Test
    fun `the api version and the release are readable without logging in`() =
        deweyServer {
            val response = api.getApiVersion()

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(api.apiVersion, response.body().version)
            assertEquals("v1.2.3", response.body().release)
        }
}
