package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.common.imagePreview
import io.dewey.server.database.access.addMissingImagePreviews
import io.dewey.server.database.access.getOrCreateImage
import io.dewey.server.database.access.imagePreviews
import io.dewey.server.database.access.keepAddingImagePreviews
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.jpegBytes
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.registerWithAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ImagePreviewTest : DeweyTest() {
    @Test
    fun `books, series and authors carry the size and blur of their images`() =
        deweyServer {
            val libId = newLibrary("lib")
            val authorId = newAuthor("Frank Herbert", libId)
            val seriesId = newSeries("Dune", libId)
            val bookId = newBook("Dune", libId, authors = listOf(authorId), series = listOf(seriesId))
            transaction {
                val imageId = getOrCreateImage(jpegBytes(width = 300, height = 200), null)!!
                BookTable.update({ BookTable.id eq bookId }) { it[coverId] = imageId }
                AuthorTable.update({ AuthorTable.id eq authorId }) { it[AuthorTable.imageId] = imageId }
            }
            addMissingImagePreviews()
            val token = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY))

            val preview = api.getBook(bookId, libId, token).body().coverPreview!!
            assertEquals(300 to 200, preview.width to preview.height)
            assertTrue(preview.blur.startsWith("data:image/jpeg;base64,"))
            assertTrue(
                preview.blur.length < 1200,
                "every list carries it, so it has to stay small: ${preview.blur.length}",
            )
            assertEquals(preview, api.getAuthor(authorId, libId, token).body().imagePreview)
            assertEquals(listOf(preview), api.getSeries(seriesId, libId, token).body().bookCoverPreviews)
        }

    @Test
    fun `an image stored while the server runs gets a preview`() =
        runBlocking {
            val job = launch(Dispatchers.IO) { keepAddingImagePreviews() }
            // The first can still be found by the search for images without a preview, but not the second
            repeat(2) {
                val id = transaction { getOrCreateImage(jpegBytes(width = 300, height = 200), null)!! }
                withTimeout(10.seconds) {
                    while (transaction { imagePreviews(listOf(id)) }.isEmpty()) delay(10.milliseconds)
                }
            }
            job.cancelAndJoin()
        }

    @Test
    fun `a webp has a preview too`() {
        val webp =
            Base64.decode(
                "UklGRjwAAABXRUJQVlA4IDAAAADQAQCdASoDAAIAAgA0JaACdLoB+AADsAD+8MQL/yC5YXXI1/8gP+QH/ID/+PIAAAA=",
            )
        val preview = runBlocking { imagePreview(webp) }!!
        assertEquals(3 to 2, preview.width to preview.height)
    }
}
