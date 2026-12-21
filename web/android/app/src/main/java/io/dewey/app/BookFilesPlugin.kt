package io.dewey.app

import android.Manifest
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@CapacitorPlugin(
    name = "BookFiles",
    permissions = [Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS])],
)
class BookFilesPlugin : Plugin() {
    private val disk = BookFolders.disk

    private val waits = Executors.newCachedThreadPool()

    private val onPlayState: (String, Long?) -> Unit = { bookId, positionMs ->
        notifyListeners(
            "position",
            JSObject().put("bookId", bookId).put("unsyncedPositionMs", positionMs ?: JSONObject.NULL),
        )
    }

    private val work get() = WorkManager.getInstance(context)

    private val listener: (String, JSObject, Boolean) -> Unit = { event, data, retain ->
        notifyListeners(event, data, retain)
    }

    override fun load() {
        BookFolders.listener = listener
        PlayStates.onChange = onPlayState
    }

    // When the app is reopened, the new activity can start before the old one is destroyed. Don't remove the new
    // activity's listener then.
    override fun handleOnDestroy() {
        if (BookFolders.listener === listener) BookFolders.listener = null
        if (PlayStates.onChange === onPlayState) PlayStates.onChange = null
    }

    private fun onDisk(
        call: PluginCall,
        block: () -> JSObject?,
    ) = disk.execute {
        try {
            call.resolve(block() ?: JSObject())
        } catch (e: Exception) {
            call.reject(e.message ?: e.toString(), e)
        }
    }

    // The progress notification is all a download shows while the app is closed, so it asks once. A download runs
    // either way.
    @PluginMethod
    fun download(call: PluginCall) {
        val asked =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                getPermissionState("notifications") != PermissionState.PROMPT
        if (asked) enqueue(call) else requestPermissionForAlias("notifications", call, "afterNotificationPrompt")
    }

    @PermissionCallback
    private fun afterNotificationPrompt(call: PluginCall) = enqueue(call)

    private fun enqueue(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!).apply { mkdirs() }
            val request =
                BookFolders.DownloadRequest(
                    title = call.getString("title")!!,
                    record = call.getString("record")!!,
                    files = Json.decodeFromString(call.getArray("files")!!.toString()),
                )
            BookFolders.writeRequest(dir, request)
            work.enqueueUniqueWork(dir.name, ExistingWorkPolicy.KEEP, workRequest(dir.name))
            null
        }

    private fun workRequest(name: String) =
        OneTimeWorkRequestBuilder<BookDownloadWorker>()
            .setInputData(workDataOf(BookDownloadWorker.DIR to name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(BookDownloadWorker.TAG)
            .addTag(DIR_TAG + name)
            .build()

    private fun runningWork(): List<Pair<String, WorkInfo>> =
        work.getWorkInfosByTag(BookDownloadWorker.TAG).get().filter { !it.state.isFinished }.mapNotNull { info ->
            info.tags
                .firstOrNull { it.startsWith(DIR_TAG) }
                ?.removePrefix(DIR_TAG)
                ?.let { it to info }
        }

    private fun runningDownloads(): List<String> = runningWork().map { it.first }

    // Progress comes from the files on disk, because a download waiting for the network or a retry has none of its own.
    @PluginMethod
    fun running(call: PluginCall) =
        onDisk(call) {
            val downloads = JSArray()
            for (name in runningDownloads()) {
                val dir = BookFolders.folder(context, name)
                val request = runCatching { BookFolders.readRequest(dir) }.getOrNull() ?: continue
                downloads.put(
                    JSObject()
                        .put("dir", name)
                        .put("record", request.record)
                        .put("progress", request.downloaded(dir).toDouble() / request.total),
                )
            }
            JSObject().put("downloads", downloads)
        }

    // A failed download can wait hours for its next try, so a login starts it again right away.
    @PluginMethod
    fun retryWaiting(call: PluginCall) =
        onDisk(call) {
            for ((name, info) in runningWork()) {
                if (info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount > 0) {
                    work.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, workRequest(name))
                }
            }
            null
        }

    @PluginMethod
    fun cancel(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!)
            work.cancelUniqueWork(dir.name).result.get()
            dir.deleteRecursively()
            BookFolders.emitOutcome(dir.name, "cancelled")
            null
        }

    @PluginMethod
    fun save(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!)
            // Only into a folder that still exists, so a save that lands after the folder was removed fails instead
            // of bringing it back.
            if (!dir.isDirectory) throw IOException("${dir.name} was removed")
            BookFolders
                .writeRecord(dir, PlayStates.keepUnsynced(dir, JSONObject(call.getString("record")!!)).toString())
            null
        }

    @PluginMethod
    fun load(call: PluginCall) =
        onDisk(call) {
            val running = runningDownloads().toSet()
            val records = JSArray()
            for (dir in BookFolders
                .root(context)
                .listFiles()
                .orEmpty()
                .filter { it.isDirectory }) {
                val record = BookFolders.readRecord(dir)
                when {
                    record != null -> records.put(record)
                    dir.name !in running -> dir.deleteRecursively()
                }
            }
            JSObject().put("records", records)
        }

    @PluginMethod
    fun open(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!)
            val names = call.getObject("names")!!
            val paths = JSObject()
            var bytes = 0L
            for (id in names.keys()) {
                val file = BookFolders.file(dir, names.getString(id)!!)
                if (!file.isFile) throw IOException("${file.name} is missing")
                paths.put(id, file.path)
                bytes += file.length()
            }
            JSObject().put("paths", paths).put("bytes", bytes)
        }

    @PluginMethod
    fun remove(call: PluginCall) =
        onDisk(call) {
            BookFolders.folder(context, call.getString("dir")!!).deleteRecursively()
            null
        }

    @PluginMethod
    fun clearAll(call: PluginCall) =
        onDisk(call) {
            work.cancelAllWorkByTag(BookDownloadWorker.TAG).result.get()
            BookFolders.root(context).deleteRecursively()
            null
        }

    private fun ref(call: PluginCall) = PlayStates.Ref(call.getString("libraryId")!!, call.getString("bookId")!!)

    @PluginMethod
    fun setPosition(call: PluginCall) =
        waits.execute {
            runCatching {
                PlayStates.setPosition(context, ref(call), (call.data.get("positionMs") as Number).toLong()).get()
            }.onSuccess { call.resolve(JSObject().put("outcome", it)) }
                .onFailure { call.reject(it.cause?.message ?: it.message, it as? Exception) }
        }

    @PluginMethod
    fun flushPosition(call: PluginCall) =
        waits.execute {
            runCatching { PlayStates.flush(context, ref(call)).get() }
                .onSuccess { call.resolve() }
                .onFailure {
                    val cause = it.cause ?: it
                    call
                        .reject(
                            cause.message,
                            if (cause is IOException && cause !is ServerApi.Failed) OFFLINE else null,
                        )
                }
        }

    @PluginMethod
    fun available(call: PluginCall) = onDisk(call) { JSObject().put("bytes", context.filesDir.usableSpace) }

    private companion object {
        const val DIR_TAG = "dir:"

        const val OFFLINE = "offline"
    }
}
