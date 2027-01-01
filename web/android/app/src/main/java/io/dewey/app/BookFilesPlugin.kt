package io.dewey.app

import android.Manifest
import android.os.Build
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException

// The page's calls for downloaded books. Downloads runs the downloads, and BookFolders keeps the files.
@CapacitorPlugin(
    name = "BookFiles",
    permissions = [Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS])],
)
class BookFilesPlugin : Plugin() {
    @Serializable
    private class StoredBook(
        val record: String,
        val unsynced: PlayStates.Progress? = null,
    )

    @Serializable
    private class StoredBooks(
        val books: List<StoredBook>,
    )

    @Serializable
    private class RunningDownloads(
        val downloads: List<Downloads.Running>,
    )

    @Serializable
    private class OpenFiles(
        val paths: Map<String, String>,
        val bytes: Long,
    )

    private val downloads by lazy { Downloads(context) }

    private val scope = CoroutineScope(Dispatchers.IO)

    // Never cancelled, so a save or a remove still runs after the page is gone.
    private val disk = CoroutineScope(SupervisorJob() + BookFolders.disk)

    private val onProgress: (Downloads.Progress) -> Unit = { notifyListeners("progress", toPage(it)) }

    override fun load() {
        Downloads.onProgress = onProgress
        scope.launch { downloads.waiting().collect { it.forEach(onProgress) } }
    }

    // Someone who opens the app expects the downloads to go on.
    override fun handleOnResume() {
        // Fails when the phone is full, and the next resume then tries again.
        disk.launch { runCatching { downloads.retryNow() } }
    }

    // When the app is reopened, the new activity can start before the old one is destroyed. Don't remove the new
    // activity's listener then.
    override fun handleOnDestroy() {
        scope.cancel()
        if (Downloads.onProgress === onProgress) Downloads.onProgress = null
    }

    private fun onDisk(
        call: PluginCall,
        block: () -> JSObject?,
    ) = disk.launch {
        try {
            call.resolve(block() ?: JSObject())
        } catch (e: Exception) {
            call.reject(e.message ?: e.toString(), e)
        }
    }

    private fun folder(call: PluginCall) = BookFolders.folder(context, call.getString("dir")!!)

    // The progress notification is all a download shows while the app is closed, so it asks once. The download does not
    // wait for the answer, because it runs either way, and Capacitor forgets the call when the page reloads meanwhile.
    @PluginMethod
    fun download(call: PluginCall) {
        onDisk(call) {
            val dir = folder(call).apply { mkdirs() }
            BookFolders.writeRequest(dir, fromPage(call.data))
            downloads.start(dir.name, call.getBoolean("wifiOnly")!!)
            null
        }
        val asked =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                getPermissionState("notifications") != PermissionState.PROMPT
        if (!asked) requestPermissionForAlias("notifications", call, "afterNotificationPrompt")
    }

    // Capacitor only asks for a permission when there is a callback for the answer.
    @PermissionCallback
    private fun afterNotificationPrompt(call: PluginCall?) = Unit

    @PluginMethod
    fun running(call: PluginCall) = onDisk(call) { toPage(RunningDownloads(downloads.running())) }

    // Resolves with the record once the download is done, and rejects once it failed or was cancelled. This also works
    // for a download that ended long ago.
    @PluginMethod
    fun settled(call: PluginCall) {
        val dir = folder(call)
        scope.launch {
            downloads.awaitEnd(dir.name)
            onDisk(call) {
                val book = stored(dir)
                if (book == null) throw IOException(BookFolders.readRequest(dir)?.error ?: "The download was cancelled")
                toPage(book)
            }
        }
    }

    @PluginMethod
    fun restart(call: PluginCall) =
        onDisk(call) {
            downloads.restartAll(call.getBoolean("wifiOnly")!!)
            null
        }

    // Fails once the book is removed. Creating its folder again would bring the book back.
    @PluginMethod
    fun save(call: PluginCall) =
        onDisk(call) {
            BookFolders.writeRecord(folder(call), call.getString("record")!!)
            null
        }

    // Also deletes what is left of downloads that neither run nor failed.
    @PluginMethod
    fun load(call: PluginCall) =
        onDisk(call) {
            val unfinished = downloads.unfinishedNames()
            val books =
                BookFolders.all(context).mapNotNull { dir ->
                    val book = stored(dir)
                    val isLeftover =
                        book == null && dir.name !in unfinished && BookFolders.readRequest(dir)?.error == null
                    if (isLeftover) dir.deleteRecursively()
                    book
                }
            toPage(StoredBooks(books))
        }

    private fun stored(dir: File) =
        BookFolders.readRecord(dir)?.let { record ->
            StoredBook(record, PlayStates.unsent(context).read(BookFolders.bookIdOf(record))?.progress)
        }

    @PluginMethod
    fun open(call: PluginCall) =
        onDisk(call) {
            val names: Map<String, String> = fromPage(call.getObject("names")!!)
            val files = names.mapValues { (_, name) -> BookFolders.file(folder(call), name) }
            files.values.find { !it.isFile }?.let { throw IOException("${it.name} is missing") }
            toPage(OpenFiles(files.mapValues { it.value.path }, files.values.sumOf { it.length() }))
        }

    // Also stops the download if the book still has one.
    @PluginMethod
    fun remove(call: PluginCall) =
        onDisk(call) {
            val dir = folder(call)
            downloads.cancel(dir.name)
            dir.deleteRecursively()
            null
        }

    @PluginMethod
    fun clearAll(call: PluginCall) =
        onDisk(call) {
            downloads.cancelAll()
            BookFolders.root(context).deleteRecursively()
            PlayStates.unsent(context).clear()
            null
        }

    @PluginMethod
    fun available(call: PluginCall) = onDisk(call) { JSObject().put("bytes", context.filesDir.usableSpace) }
}
