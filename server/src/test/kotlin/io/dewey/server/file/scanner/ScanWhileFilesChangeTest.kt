package io.dewey.server.file.scanner

import io.dewey.client.models.FileScanner
import io.dewey.client.models.JobType
import io.dewey.client.models.MetadataLanguage
import io.dewey.client.models.MetadataRegion
import io.dewey.client.models.StartJobs
import io.dewey.client.models.UpdateLibrary
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.config.DeweyConfig
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.coroutines.delay
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.absolutePathString
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class ScanWhileFilesChangeTest : DeweyTest() {
    override fun configure(dataDir: Path) = DeweyConfig(dataDir = dataDir, settleMillis = 50, batchQuietMillis = 100)

    private val sourceMp3: Path =
        generateSequence(Path.of("").toAbsolutePath()) { it.parent }
            .map { it.resolve("test-resources") }
            .first { it.isDirectory() }
            .resolve("Terry Pratchett/Good Omens/Good Omens.mp3")

    private fun book(
        root: Path,
        title: String,
    ): Path {
        val folder = root.resolve("An Author").resolve(title).also { it.createDirectories() }
        val file = sourceMp3.copyTo(folder.resolve("$title.mp3"))
        // Already settled, so the watcher reads it at once instead of postponing it
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() - 60_000))
        return folder
    }

    private suspend fun ApplicationTestBuilder.titles(
        library: Uuid,
        admin: Headers,
    ): List<String> =
        api
            .listBooks(library, limit = 500, headers = admin)
            .body()
            .items
            .map { it.title }
            .sorted()

    private suspend fun eventually(
        timeout: Duration,
        describe: suspend () -> String,
        until: suspend () -> Boolean,
    ) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (System.nanoTime() < deadline) {
            if (until()) return
            delay(100.milliseconds)
        }
        throw AssertionError("Timed out waiting for: ${describe()}")
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun `books added and deleted while full scans run leave the library as the disk is`() =
        deweyServer {
            val admin = bearer(login("admin"))
            val root = dataDir.resolve("library").also { it.createDirectories() }
            val expected = (0 until 40).map { "Book $it" }.toSortedSet()
            expected.forEach { book(root, it) }
            val library =
                api
                    .createLibrary(
                        UpdateLibrary(
                            combineFileScannerFields = true,
                            combineMetadataAgentFields = true,
                            fileScanners = listOf(FileScanner("AudioTagScanner"), FileScanner("AudioFolderScanner")),
                            folders = listOf(root.absolutePathString()),
                            language = MetadataLanguage.English,
                            metadataAgents = emptyList(),
                            name = "Changing",
                            preferEmbeddedMetadata = false,
                            region = MetadataRegion.US,
                        ),
                        admin,
                    ).body()
                    .id

            // A scan asked for at every step, so one is queued or running through every change, however fast they are
            repeat(15) { step ->
                val type = if (step % 3 == 0) JobType.REANALYZE else JobType.SCAN
                val scan = StartJobs(type = type, libraryIds = listOf(library))
                assertEquals(HttpStatusCode.Accepted, api.startJobs(scan, admin).status)
                val added = "Book ${100 + step}"
                book(root, added)
                expected += added
                val deleted = "Book $step"
                root.resolve("An Author").resolve(deleted).deleteRecursively()
                expected -= deleted
                delay(20.milliseconds)
            }

            eventually(30.seconds, { "the library to match the disk, saw ${titles(library, admin)}" }) {
                titles(library, admin) == expected.toList()
            }
            // Long enough for any change or scan still in flight to run, which must not undo what matched
            delay(1.seconds)
            assertEquals(expected.toList(), titles(library, admin))
        }
}
