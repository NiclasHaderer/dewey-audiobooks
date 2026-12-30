package io.dewey.server.file.scanner

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.models.FileScanner
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.ImageTable
import io.dewey.server.deweyServer
import io.dewey.server.newLibrary
import io.dewey.server.pngBytes
import io.dewey.server.registerWithAccess
import io.dewey.server.scanToEnd
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.mp.KoinPlatform.getKoin
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class HostileFilesTest : DeweyTest() {
    private val root get() = dataDir.resolve("library")

    private fun scanned(): Uuid =
        newLibrary(
            "lib",
            folders = listOf(root.absolutePathString()),
            fileScanners = listOf(FileScanner("AudioTagScanner")),
        ).also { getKoin().get<LibraryImportPipeline>().scanToEnd(it) }

    @Test
    fun `a series index that is not a number JSON knows does not break the book list`() =
        deweyServer {
            hostileMp3(
                root.resolve("1.mp3"),
                text("TPE1", "Mallory"),
                text("TALB", "Evil"),
                userText("SERIES", "S"),
                userText("CATALOGNUMBER", "1e39"),
            )
            hostileMp3(
                root.resolve("2.mp3"),
                text("TPE1", "Mallory"),
                text("TALB", "Worse"),
                userText("SERIES", "S #${"9".repeat(41)}"),
            )
            val library = scanned()
            val token = bearer(registerWithAccess("reader", library, LibraryPermissionLevel.READONLY))

            val books = api.listBooks(library, headers = token)

            assertEquals(HttpStatusCode.OK, books.status)
            assertEquals(2, books.body().items.size)
        }

    @Test
    fun `a file adds no more than a hundred authors`() {
        hostileFlac(root.resolve("1.flac"), List(1000) { "ARTIST=Artist $it" } + "ALBUM=Evil")
        scanned()

        assertEquals(100, transaction { AuthorTable.selectAll().count() })
    }

    @Test
    fun `a cover in a file may not be larger than a downloaded one`() {
        hostileMp3(
            root.resolve("1.mp3"),
            text("TPE1", "Mallory"),
            text("TALB", "Evil"),
            picture(pngBytes(*ByteArray(17 * 1024 * 1024))),
        )
        scanned()

        assertEquals(0, transaction { ImageTable.selectAll().count() })
    }
}
