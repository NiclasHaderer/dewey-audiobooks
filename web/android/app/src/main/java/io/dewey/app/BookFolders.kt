package io.dewey.app

import android.content.Context
import com.getcapacitor.JSObject
import org.json.JSONObject
import java.io.File
import java.io.IOException

// Each downloaded book is a folder of its own. The record is written once every file is in, so a folder without one
// is a download that never finished. While a download runs, its job file holds what the worker needs.
object BookFolders {
    const val RECORD = "book.json"
    const val RECORD_COPY = "book.json.copy"
    const val JOB = "download.json"

    // Set while the app's page is open. The worker runs without it, and the page then learns the outcome from the
    // folders the next time it loads them.
    @Volatile
    var listener: ((event: String, data: JSObject, retain: Boolean) -> Unit)? = null

    fun root(context: Context) = File(context.filesDir, "books")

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

    class JobFile(
        val name: String,
        val url: String,
        val size: Long,
    )

    class Job(
        json: JSONObject,
    ) {
        val title: String = json.getString("title")
        val record: String = json.getString("record")
        val authorization: String = json.getString("authorization")
        val files =
            json.getJSONArray("files").let { array ->
                (0 until array.length()).map { array.getJSONObject(it) }.map {
                    JobFile(it.getString("name"), it.getString("url"), it.getLong("size"))
                }
            }
        val total = files.sumOf { it.size }.coerceAtLeast(1)

        // A file longer than planned is fetched anew, so it counts as nothing.
        fun downloaded(dir: File) = files.sumOf { file -> file(dir, file.name).length().takeIf { it <= file.size } ?: 0 }
    }

    fun readJob(dir: File) = Job(JSONObject(File(dir, JOB).readText()))

    // A worker run can start while the job is being rewritten, so it only ever sees the whole old or the whole new one.
    fun writeJob(
        dir: File,
        job: JSONObject,
    ) {
        val partial = File(dir, "$JOB.partial").apply { writeText(job.toString()) }
        if (!partial.renameTo(File(dir, JOB))) throw IOException("Could not write the job of ${dir.name}")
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
