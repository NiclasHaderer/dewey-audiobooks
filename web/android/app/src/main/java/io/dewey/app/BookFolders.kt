package io.dewey.app

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

// Each downloaded book is a folder of its own. The record is written once every file is in, so a folder without one
// is a download that never finished. Until then its request file holds what the worker needs, and why it failed if it
// did. The record is the page's own, so a position the server does not have yet is kept in a file next to it.
object BookFolders {
    const val RECORD = "book.json"
    const val REQUEST = "download.json"
    private const val UNSYNCED = "unsynced.json"

    // Set while the app's page is open. The worker runs without it.
    @Volatile
    var onProgress: ((dir: String, progress: Float) -> Unit)? = null

    // File work stays off the bridge thread, and in one queue, so a remove cannot overtake the save before it.
    val disk: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    fun root(context: Context) = File(context.filesDir, "books")

    fun findBook(
        root: File,
        bookId: String,
    ): File? = root.listFiles().orEmpty().find { dir -> readRecord(dir)?.let(::bookId) == bookId }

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

    fun readRequest(dir: File): DownloadRequest = appJson.decodeFromString(File(dir, REQUEST).readText())

    fun writeRequest(
        dir: File,
        request: DownloadRequest,
    ) = write(dir, REQUEST, appJson.encodeToString(request))

    fun writeError(
        dir: File,
        error: String,
    ) = writeRequest(dir, readRequest(dir).copy(error = error))

    fun writeRecord(
        dir: File,
        record: String,
    ) = write(dir, RECORD, record)

    fun readRecord(dir: File): String? = runCatching { File(dir, RECORD).readText().also(::bookId) }.getOrNull()

    // All the app itself reads from a record.
    @Serializable
    private class Record(
        val book: Book,
    ) {
        @Serializable
        class Book(
            val id: String,
        )
    }

    fun bookId(record: String): String = appJson.decodeFromString<Record>(record).book.id

    fun readUnsynced(dir: File): PlayStates.Progress? =
        File(dir, UNSYNCED).takeIf { it.isFile }?.readText()?.let(appJson::decodeFromString)

    fun writeUnsynced(
        dir: File,
        progress: PlayStates.Progress,
    ) = write(dir, UNSYNCED, appJson.encodeToString(progress))

    fun clearUnsynced(dir: File) {
        File(dir, UNSYNCED).delete()
    }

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
