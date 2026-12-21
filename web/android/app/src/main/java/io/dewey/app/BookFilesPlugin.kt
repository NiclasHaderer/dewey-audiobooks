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
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@CapacitorPlugin(
    name = "BookFiles",
    permissions = [Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS])],
)
class BookFilesPlugin : Plugin() {
    // File work stays off the bridge thread, and in one queue, so a remove cannot overtake the save before it.
    private val disk = Executors.newSingleThreadExecutor()

    private val work get() = WorkManager.getInstance(context)

    private val listener: (String, JSObject, Boolean) -> Unit = { event, data, retain -> notifyListeners(event, data, retain) }

    override fun load() {
        BookFolders.listener = listener
    }

    // When the app is reopened, the new activity can start before the old one is destroyed. Don't remove the new
    // activity's listener then.
    override fun handleOnDestroy() {
        if (BookFolders.listener === listener) BookFolders.listener = null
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
        val asked = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || getPermissionState("notifications") != PermissionState.PROMPT
        if (asked) enqueue(call) else requestPermissionForAlias("notifications", call, "afterNotificationPrompt")
    }

    @PermissionCallback
    private fun afterNotificationPrompt(call: PluginCall) = enqueue(call)

    private fun enqueue(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!).apply { mkdirs() }
            val job =
                JSONObject()
                    .put("title", call.getString("title"))
                    .put("record", call.getString("record"))
                    .put("files", call.getArray("files"))
                    .put("authorization", call.getString("authorization"))
            // Parsed once here, so a job the worker could not read fails this call instead of the download.
            BookFolders.Job(job)
            BookFolders.writeJob(dir, job)
            work.enqueueUniqueWork(dir.name, ExistingWorkPolicy.KEEP, request(dir.name))
            null
        }

    private fun request(name: String) =
        OneTimeWorkRequestBuilder<BookDownloadWorker>()
            .setInputData(workDataOf(BookDownloadWorker.DIR to name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(BookDownloadWorker.TAG)
            .addTag(DIR_TAG + name)
            .build()

    private fun runningWork(): List<Pair<String, WorkInfo>> =
        work.getWorkInfosByTag(BookDownloadWorker.TAG).get().filter { !it.state.isFinished }.mapNotNull { info ->
            info.tags.firstOrNull { it.startsWith(DIR_TAG) }?.removePrefix(DIR_TAG)?.let { it to info }
        }

    private fun runningDownloads(): List<String> = runningWork().map { it.first }

    // Progress comes from the files on disk, because a download waiting for the network or a retry has none of its own.
    @PluginMethod
    fun running(call: PluginCall) =
        onDisk(call) {
            val downloads = JSArray()
            for (name in runningDownloads()) {
                val dir = BookFolders.folder(context, name)
                val job = runCatching { BookFolders.readJob(dir) }.getOrNull() ?: continue
                downloads.put(
                    JSObject()
                        .put("dir", name)
                        .put("record", job.record)
                        .put("progress", job.downloaded(dir).toDouble() / job.total),
                )
            }
            JSObject().put("downloads", downloads)
        }

    @PluginMethod
    fun authorize(call: PluginCall) =
        onDisk(call) {
            val authorization = call.getString("authorization")!!
            for ((name, info) in runningWork()) {
                val dir = BookFolders.folder(context, name)
                val job = runCatching { JSONObject(File(dir, BookFolders.JOB).readText()) }.getOrNull() ?: continue
                BookFolders.writeJob(dir, job.put("authorization", authorization))
                // After a failure, WorkManager can wait hours before it tries again. The new token may be all the
                // download needs, so start it right away.
                if (info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount > 0) {
                    work.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request(name))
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
            BookFolders.writeRecord(dir, call.getString("record")!!)
            null
        }

    @PluginMethod
    fun load(call: PluginCall) =
        onDisk(call) {
            val running = runningDownloads().toSet()
            val records = JSArray()
            for (dir in BookFolders.root(context).listFiles().orEmpty().filter { it.isDirectory }) {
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

    @PluginMethod
    fun available(call: PluginCall) = onDisk(call) { JSObject().put("bytes", context.filesDir.usableSpace) }

    private companion object {
        const val DIR_TAG = "dir:"
    }
}
