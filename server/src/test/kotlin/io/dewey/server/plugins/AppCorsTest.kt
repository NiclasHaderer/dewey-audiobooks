package io.dewey.server.plugins

import io.dewey.server.DeweyTest
import io.dewey.server.deweyServer
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppCorsTest : DeweyTest() {
    @Test
    fun `the app may send the bearer header to the server`() =
        deweyServer {
            val response =
                client.options("/api/libraries") {
                    header(HttpHeaders.Origin, "http://localhost")
                    header(HttpHeaders.AccessControlRequestMethod, "PATCH")
                    header(HttpHeaders.AccessControlRequestHeaders, "authorization")
                }

            assertEquals(HttpStatusCode.NoContent, response.status)
            assertEquals("http://localhost", response.headers[HttpHeaders.AccessControlAllowOrigin])
            assertTrue(response.headers[HttpHeaders.AccessControlAllowHeaders]!!.contains("Authorization"))
            assertTrue(response.headers[HttpHeaders.AccessControlAllowMethods]!!.contains("PATCH"))
            assertNull(
                response.headers[HttpHeaders.AccessControlAllowCredentials],
                "with credentials a page could send the session cookie along",
            )
        }

    @Test
    fun `the app can read an expired session`() =
        deweyServer {
            val response = client.get("/api/libraries") { header(HttpHeaders.Origin, "http://localhost") }

            assertEquals(HttpStatusCode.Unauthorized, response.status)
            assertEquals(
                "http://localhost",
                response.headers[HttpHeaders.AccessControlAllowOrigin],
                "without it the page cannot see the 401 and takes the server for unreachable instead of renewing",
            )
        }

    @Test
    fun `another origin is not let in`() =
        deweyServer {
            val response =
                client.options("/api/libraries") {
                    header(HttpHeaders.Origin, "https://elsewhere.example")
                    header(HttpHeaders.AccessControlRequestMethod, "GET")
                    header(HttpHeaders.AccessControlRequestHeaders, "authorization")
                }

            assertNull(response.headers[HttpHeaders.AccessControlAllowOrigin])
        }

    @Test
    fun `the web app's own requests still go through`() =
        deweyServer {
            assertEquals(
                HttpStatusCode.OK,
                client.get("/api/version") { header(HttpHeaders.Origin, "https://dewey.example") }.status,
                "the server cannot tell its own origin behind a reverse proxy, so an unknown one is never turned away",
            )
        }
}
