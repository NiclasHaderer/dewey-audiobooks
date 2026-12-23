package io.dewey.app

import android.content.Context
import com.getcapacitor.JSObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Each downloaded book is a folder of its own. The record is written once every file is in, so a folder without one
// is a download that never finished. While a download runs, its request file holds what the worker needs.
object BookFolders {
    const val RECORD = "book.json"
    const val RECORD_COPY = "book.json.copy"
    const val REQUEST = "download.json"

    // Set while the app's page is open. The worker runs without it, and the page then learns the outcome from the
    // folders the next time it loads them.
    @Volatile
    var listener: ((event: String, data: JSObject, retain: Boolean) -> Unit)? = null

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
    ) {
        val total get() = files.sumOf { it.size }.coerceAtLeast(1)

        // A file longer than planned is fetched anew, so it counts as nothing.
        fun downloaded(dir: File) =
            files.sumOf { file -> file(dir, file.name).length().takeIf { it <= file.size } ?: 0 }
    }

    // A download can be older than the installed app, whose requests may no longer have all of its fields.
    private val lenient = Json { ignoreUnknownKeys = true }

    fun readRequest(dir: File): DownloadRequest = lenient.decodeFromString(File(dir, REQUEST).readText())

    fun writeRequest(
        dir: File,
        request: DownloadRequest,
    ) {
        val partial = File(dir, "$REQUEST.partial").apply { writeText(Json.encodeToString(request)) }
        if (!partial.renameTo(File(dir, REQUEST))) throw IOException("Could not write the request of ${dir.name}")
    }

    // Written twice, copy first, so a write cut off halfway always leaves one whole version to load.
    fun writeRecord(
        dir: File,
        record: String,
    ) {
        File(dir, RECORD_COPY).writeText(record)
        File(dir, RECORD).writeText(record)
    }

    fun readRecord(dir: File): String? =
        listOf(RECORD, RECORD_COPY).firstNotNullOfOrNull { name ->
            runCatching { File(dir, name).readText().also { JSONObject(it) } }.getOrNull()
        }

    fun emitProgress(
        dir: String,
        progress: Float,
    ) = listener?.invoke("progress", JSObject().put("dir", dir).put("progress", progress.toDouble()), false)

    // Kept until the page listens, so an outcome that lands while it is starting up is not lost.
    fun emitOutcome(
        dir: String,
        type: String,
        error: String? = null,
        record: String? = null,
    ) = listener?.invoke(
        "outcome",
        JSObject()
            .put("dir", dir)
            .put("type", type)
            .put("error", error)
            .put("record", record?.let { JSObject(it) }),
        true,
    )
}
