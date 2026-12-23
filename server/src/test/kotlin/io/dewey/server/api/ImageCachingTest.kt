package io.dewey.server.api

import io.dewey.auth.interactions.SESSION_COOKIE
import io.dewey.client.models.ImageSize
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.common.imagePreview
import io.dewey.server.cookie
import io.dewey.server.database.access.getOrCreateImage
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.jpegBytes
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.pngBytes
import io.dewey.server.registerWithAccess
import io.ktor.client.statement.readRawBytes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ImageCachingTest : DeweyTest() {
    @Test
    fun `a cover is served with an immutable cache entry`() =
        withCover(pngBytes(1, 2, 3)) { token, imageId ->
            val response = api.getImageFile(imageId, headers = bearer(token))

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("image/png", response.headers[HttpHeaders.ContentType])
            assertEquals("\"$imageId\"", response.headers[HttpHeaders.ETag])
            assertEquals(
                "private, max-age=31536000, immutable",
                response.headers[HttpHeaders.CacheControl],
                "an image id always maps to the same bytes, so a client may keep it offline",
            )
        }

    @Test
    fun `an img tag loads a cover with the access cookie alone`() =
        withCover(pngBytes(1, 2, 3)) { token, imageId ->
            assertEquals(HttpStatusCode.OK, api.getImageFile(imageId, headers = cookie(SESSION_COOKIE, token)).status)
        }

    @Test
    fun `a cached cover is not sent again`() =
        withCover(pngBytes(1, 2, 3)) { token, imageId ->
            val headers =
                Headers.build {
                    appendAll(bearer(token))
                    append(HttpHeaders.IfNoneMatch, "\"$imageId\"")
                }
            val response = api.getImageFile(imageId, headers = headers)

            assertEquals(HttpStatusCode.NotModified, response.status)
            assertEquals(0, response.readRawBytes().size)
        }

    @Test
    fun `a small cover is at most 480 pixels wide with a cache entry of its own`() =
        withCover(jpegBytes(width = 1200, height = 600)) { token, imageId ->
            val response = api.getImageFile(imageId, ImageSize.SMALL, bearer(token))

            assertEquals("\"$imageId-SMALL\"", response.headers[HttpHeaders.ETag])
            val small = imagePreview(response.readRawBytes())!!
            assertEquals(480 to 240, small.width to small.height)
        }

    @Test
    fun `a cover that cannot be decoded is served as it is`() =
        withCover(pngBytes(1, 2, 3)) { token, imageId ->
            val response = api.getImageFile(imageId, ImageSize.SMALL, bearer(token))

            assertEquals("image/png", response.headers[HttpHeaders.ContentType])
            assertContentEquals(pngBytes(1, 2, 3), response.readRawBytes())
        }

    @Test
    fun `an image the browser could execute is not served as one`() =
        withCover("<svg xmlns=\"http://www.w3.org/2000/svg\"><script/></svg>".toByteArray()) { token, imageId ->
            val response = api.getImageFile(imageId, headers = bearer(token))

            assertEquals(
                "application/octet-stream",
                response.headers[HttpHeaders.ContentType],
                "an svg served as an image type would run its scripts on our own origin",
            )
            assertEquals("nosniff", response.headers["X-Content-Type-Options"])
            assertTrue(response.headers["Content-Security-Policy"]!!.contains("sandbox"))
        }

    private fun withCover(
        bytes: ByteArray,
        block: suspend ApplicationTestBuilder.(String, Uuid) -> Unit,
    ) = deweyServer {
        val libId = newLibrary("lib", folders = listOf("/media/books"))
        val bookId = newBook("Dune", libId)
        val imageId =
            transaction {
                val id = getOrCreateImage(bytes, null)!!
                BookTable.update({ BookTable.id eq bookId }) { it[coverId] = id }
                id
            }
        block(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY), imageId)
    }
}
