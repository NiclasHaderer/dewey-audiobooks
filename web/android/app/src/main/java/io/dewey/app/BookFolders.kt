package io.dewey.app

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Each downloaded book is a folder of its own. The record is written once every file is in, so a folder without one
// is a download that never finished. Until then its request file holds what the worker needs, and why it failed if it
// did.
object BookFolders {
    const val RECORD = "book.json"
    const val REQUEST = "download.json"

    // Set while the app's page is open. The worker runs without it.
    @Volatile
    var onProgress: ((dir: String, progress: Float) -> Unit)? = null

    // File work stays off the bridge thread, and in one queue, so a remove cannot overtake the save before it, and the
    // player's position cannot overtake the page's record.
    val disk: ExecutorService = Executors.newSingleThreadExecutor()

    fun root(context: Context) = File(context.filesDir, "books")

    fun findRecord(
        context: Context,
        bookId: String,
    ): Pair<File, JSONObject>? =
        root(context).listFiles().orEmpty().firstNotNullOfOrNull { dir ->
            readRecord(dir)?.let(::JSONObject)?.takeIf { it.getJSONObject("book").getString("id") == bookId }?.let {
                dir to it
            }
        }

    // The page ends every file name in the id of its track or cover.
    fun findFile(
        root: File,
        id: String,
    ): File? =
        root
            .listFiles()
            .orEmpty()
            .filter { File(it, RECORD).isFile }
            .firstNotNullOfOrNull { dir -> dir.listFiles().orEmpty().find { it.name.endsWith("--$id") } }

    // Folder and file names come from the page, which comes from whatever server was entered, so none may leave the
    // books folder.
    fun folder(
        context: Context,
        name: String,
    ): File = inside(root(context), name)

    fun file(
        dir: File,
        name: String,
    ): File = inside(dir, name)

    private fun inside(
        parent: File,
        name: String,
    ): File {
        val child = File(parent, name)
        require(child.canonicalPath.startsWith(parent.canonicalPath + File.separator)) {
            "$name is not inside ${parent.name}"
        }
        return child
    }

    @Serializable
    data class DownloadFile(
        val name: String,
        val url: String,
        val size: Long,
    )

    @Serializable
    data class DownloadRequest(
        val title: String,
        val record: String,
        val files: List<DownloadFile>,
        val error: String? = null,
    ) {
        val total get() = files.sumOf { it.size }.coerceAtLeast(1)

        fun downloaded(dir: File) = files.sumOf { file(dir, it.name).length() }
    }

    // A download can be older than the installed app, whose requests may no longer have all of its fields.
    private val lenient = Json { ignoreUnknownKeys = true }

    fun readRequest(dir: File): DownloadRequest = lenient.decodeFromString(File(dir, REQUEST).readText())

    fun writeRequest(
        dir: File,
        request: DownloadRequest,
    ) = write(dir, REQUEST, Json.encodeToString(request))

    fun writeError(
        dir: File,
        error: String,
    ) = writeRequest(dir, readRequest(dir).copy(error = error))

    fun writeRecord(
        dir: File,
        record: String,
    ) = write(dir, RECORD, record)

    fun readRecord(dir: File): String? =
        runCatching { File(dir, RECORD).readText().also { JSONObject(it) } }.getOrNull()

    // Renamed into place, so a write cut off halfway leaves the previous version whole. Synced first, because after a
    // power loss the new name could otherwise point to an empty file.
    private fun write(
        dir: File,
        name: String,
        text: String,
    ) {
        val partial = File(dir, "$name.partial")
        FileOutputStream(partial).use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        if (!partial.renameTo(File(dir, name))) throw IOException("Could not write $name of ${dir.name}")
    }
}
