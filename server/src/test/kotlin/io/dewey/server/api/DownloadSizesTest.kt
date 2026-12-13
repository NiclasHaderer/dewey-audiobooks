package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.access.getOrCreateImage
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.pngBytes
import io.dewey.server.registerWithAccess
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadSizesTest : DeweyTest() {
    @Test
    fun `a book tells the size of every file a download fetches`() =
        deweyServer {
            val libId = newLibrary("lib")
            val authorId = newAuthor("Frank Herbert", libId)
            val bookId = newBook("Dune", libId, authors = listOf(authorId))
            newTrack("Dune", "/media/lib/dune.mp3", bookId, libId, sizeBytes = 1234)
            val image = pngBytes(1, 2, 3)
            transaction {
                val imageId = getOrCreateImage(image, null)!!
                BookTable.update({ BookTable.id eq bookId }) { it[coverId] = imageId }
                AuthorTable.update({ AuthorTable.id eq authorId }) { it[AuthorTable.imageId] = imageId }
            }
            val token = bearer(registerWithAccess("listener", libId, LibraryPermissionLevel.READONLY))

            val book = api.getBook(bookId, libId, token).body()
            assertEquals(listOf(1234L), book.tracks.map { it.sizeBytes })
            assertEquals(image.size.toLong(), book.coverSizeBytes)
            assertEquals(image.size.toLong(), api.getAuthor(authorId, libId, token).body().imageSizeBytes)
        }
}
