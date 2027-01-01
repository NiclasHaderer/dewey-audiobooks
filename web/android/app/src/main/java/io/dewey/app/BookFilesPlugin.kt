package io.dewey.app

import android.Manifest
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@CapacitorPlugin(
    name = "BookFiles",
    permissions = [Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS])],
)
class BookFilesPlugin : Plugin() {
    // Never cancelled, so a save or a remove still runs after the page is gone.
    private val disk = CoroutineScope(SupervisorJob() + BookFolders.disk)

    private val onPlayState: (String, PlayStates.Progress?) -> Unit = { bookId, unsynced ->
        notifyListeners(
            "position",
            JSObject().put("bookId", bookId).put("unsynced", unsynced?.let { toPage(it) } ?: JSONObject.NULL),
        )
    }

    private val work get() = WorkManager.getInstance(context)

    private val scope = CoroutineScope(Dispatchers.IO)

    private val onProgress: (String, Float) -> Unit = { dir, progress ->
        notifyListeners("progress", JSObject().put("dir", dir).put("progress", progress.toDouble()))
    }

    override fun load() {
        BookFolders.onProgress = onProgress
        PlayStates.onChange = onPlayState
        // A download that waits has no run that could report it.
        scope.launch {
            combine(work.getWorkInfosByTagFlow(BookDownloadWorker.TAG), networks(), ::Pair)
                .collect { (infos, network) ->
                    for ((name, info) in unfinished(infos)) {
                        val request = readRequest(name) ?: continue
                        notifyListeners("progress", status(name, request).put("waiting", waitingFor(info, network)))
                    }
                }
        }
    }

    // After many failed tries the next one can be far away, but someone who opens the app expects it to go on.
    override fun handleOnResume() {
        disk.launch {
            // Fails when the phone is full, and the next resume then tries again.
            runCatching {
                for ((name, info) in unfinished().filter { (_, info) -> waitsToRetry(info) }) {
                    enqueue(name, ExistingWorkPolicy.REPLACE, BookDownloadWorker.WIFI_TAG in info.tags)
                }
            }
        }
    }

    // When the app is reopened, the new activity can start before the old one is destroyed. Don't remove the new
    // activity's listener then.
    override fun handleOnDestroy() {
        scope.cancel()
        if (BookFolders.onProgress === onProgress) BookFolders.onProgress = null
        if (PlayStates.onChange === onPlayState) PlayStates.onChange = null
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

    // The progress notification is all a download shows while the app is closed, so it asks once. The download does not
    // wait for the answer, because it runs either way, and Capacitor forgets the call when the page reloads meanwhile.
    @PluginMethod
    fun download(call: PluginCall) {
        enqueue(call)
        val asked =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                getPermissionState("notifications") != PermissionState.PROMPT
        if (!asked) requestPermissionForAlias("notifications", call, "afterNotificationPrompt")
    }

    // Capacitor only asks for a permission when there is a callback for the answer.
    @PermissionCallback
    private fun afterNotificationPrompt(call: PluginCall?) = Unit

    private fun enqueue(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!).apply { mkdirs() }
            val request =
                BookFolders.DownloadRequest(
                    title = call.getString("title")!!,
                    record = call.getString("record")!!,
                    files = appJson.decodeFromString(call.getArray("files")!!.toString()),
                )
            BookFolders.writeRequest(dir, request)
            enqueue(dir.name, ExistingWorkPolicy.KEEP, call.getBoolean("wifiOnly")!!)
            null
        }

    // Waits until WorkManager has the work, so a call that comes next finds it.
    private fun enqueue(
        name: String,
        policy: ExistingWorkPolicy,
        wifiOnly: Boolean,
    ) = work.enqueueUniqueWork(name, policy, workRequest(name, wifiOnly)).result.get()

    private fun workRequest(
        name: String,
        wifiOnly: Boolean,
    ) = OneTimeWorkRequestBuilder<BookDownloadWorker>()
        .setInputData(workDataOf(BookDownloadWorker.DIR to name))
        .setConstraints(constraints(wifiOnly))
        // Linear, because exponential waits grow to hours, and the server can be back within reach long before.
        .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
        .addTag(BookDownloadWorker.TAG)
        .addTag(DIR_TAG + name)
        .apply { if (wifiOnly) addTag(BookDownloadWorker.WIFI_TAG) }
        .build()

    // NetworkType.CONNECTED only accepts networks with internet access, but a server at home is also reachable
    // without. Before Android 9 there is no other choice. A VPN is allowed because it can be the way to the server.
    private fun constraints(wifiOnly: Boolean): Constraints {
        val network = NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        if (wifiOnly) network.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return Constraints
            .Builder()
            .setRequiredNetworkRequest(
                network.build(),
                if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
            ).build()
    }

    private fun unfinished(infos: List<WorkInfo>): List<Pair<String, WorkInfo>> =
        infos.filter { !it.state.isFinished }.mapNotNull { info ->
            info.tags
                .firstOrNull { it.startsWith(DIR_TAG) }
                ?.removePrefix(DIR_TAG)
                ?.let { it to info }
        }

    private fun unfinished() = unfinished(work.getWorkInfosByTag(BookDownloadWorker.TAG).get())

    private fun readRequest(name: String) =
        runCatching { BookFolders.readRequest(BookFolders.folder(context, name)) }.getOrNull()

    // Progress comes from the files on disk, because a download waiting for the network or a retry has none of its own.
    private fun status(
        name: String,
        request: BookFolders.DownloadRequest,
    ): JSObject =
        JSObject()
            .put("dir", name)
            .put("progress", request.downloaded(BookFolders.folder(context, name)).toDouble() / request.total)

    private val connectivity get() = context.getSystemService(ConnectivityManager::class.java)

    private fun currentNetwork() = connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.let(::networkOf)

    private fun networkOf(capabilities: NetworkCapabilities) =
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            Network.UNMETERED
        } else {
            Network.METERED
        }

    private fun networks() =
        callbackFlow {
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: android.net.Network,
                        capabilities: NetworkCapabilities,
                    ) {
                        trySend(networkOf(capabilities))
                    }

                    override fun onLost(network: android.net.Network) {
                        trySend(null)
                    }
                }
            // Android does not call back while there is no network.
            trySend(currentNetwork())
            connectivity.registerDefaultNetworkCallback(callback)
            awaitClose { connectivity.unregisterNetworkCallback(callback) }
        }.distinctUntilChanged()

    private enum class Network { METERED, UNMETERED }

    private fun hasTurn(info: WorkInfo) =
        info.state == WorkInfo.State.RUNNING && info.progress.getBoolean(BookDownloadWorker.HAS_TURN, false)

    private fun waitsToRetry(info: WorkInfo) =
        info.state == WorkInfo.State.ENQUEUED && info.nextScheduleTimeMillis > System.currentTimeMillis()

    private fun waitingFor(
        info: WorkInfo,
        network: Network?,
    ): String? =
        when {
            hasTurn(info) -> null
            info.state == WorkInfo.State.RUNNING -> "Waiting in line"
            BookDownloadWorker.WIFI_TAG in info.tags && network != Network.UNMETERED -> "Waiting for Wi-Fi"
            network == null -> "Waiting for a connection"
            waitsToRetry(info) -> "Waiting to try again"
            else -> "Waiting in line"
        }

    // Also lists the downloads that failed, which stay until the page cancels them.
    @PluginMethod
    fun running(call: PluginCall) =
        onDisk(call) {
            val unfinished = unfinished().toMap()
            val network = currentNetwork()
            val downloads = JSArray()
            for (dir in folders()) {
                val request = readRequest(dir.name) ?: continue
                val info = unfinished[dir.name]
                if (info == null && request.error == null) continue
                downloads.put(
                    status(dir.name, request)
                        .put("record", request.record)
                        .put("waiting", info?.let { waitingFor(it, network) }),
                )
            }
            JSObject().put("downloads", downloads)
        }

    // Resolves with the record once the download is done, and rejects once it failed or was cancelled. WorkManager
    // knows when that is, and the folder how it ended, so this also works for a download that ended long ago.
    @PluginMethod
    fun settled(call: PluginCall) {
        val name = call.getString("dir")!!
        scope.launch {
            work.getWorkInfosForUniqueWorkFlow(name).first { infos -> infos.all { it.state.isFinished } }
            onDisk(call) {
                stored(BookFolders.folder(context, name))
                    ?: throw IOException(readRequest(name)?.error ?: "The download was cancelled")
            }
        }
    }

    private fun stored(dir: File): JSObject? =
        BookFolders.readRecord(dir)?.let { record ->
            val unsent = PlayStates.unsent(context).read(BookFolders.bookId(record))
            JSObject().put("record", record).put("unsynced", unsent?.let { toPage(it.progress) })
        }

    // Starts every unfinished download again right away, with the current Wi-Fi setting. They continue where they
    // were, the one that had its turn first.
    @PluginMethod
    fun restart(call: PluginCall) =
        onDisk(call) {
            for ((name) in unfinished().sortedByDescending { (_, info) -> hasTurn(info) }) {
                enqueue(name, ExistingWorkPolicy.REPLACE, call.getBoolean("wifiOnly")!!)
            }
            null
        }

    @PluginMethod
    fun cancel(call: PluginCall) =
        onDisk(call) {
            val dir = BookFolders.folder(context, call.getString("dir")!!)
            work.cancelUniqueWork(dir.name).result.get()
            dir.deleteRecursively()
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
            val unfinished = unfinished().map { it.first }.toSet()
            val books = JSArray()
            for (dir in folders()) {
                val book = stored(dir)
                when {
                    book != null -> books.put(book)
                    dir.name !in unfinished && readRequest(dir.name)?.error == null -> dir.deleteRecursively()
                }
            }
            JSObject().put("books", books)
        }

    private fun folders() =
        BookFolders
            .root(context)
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory }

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
            PlayStates.unsent(context).clear()
            null
        }

    @Serializable
    private class PositionAnswer(
        val outcome: PlayStates.Outcome,
    )

    @PluginMethod
    fun setPosition(call: PluginCall) {
        val ref = PlayStates.Ref(call.getString("libraryId")!!, call.getString("bookId")!!)
        val saved = PlayStates.setPosition(context, ref, (call.data.get("positionMs") as Number).toLong())
        scope.launch {
            runCatching { saved.await() }
                .onSuccess { call.resolve(toPage(PositionAnswer(it))) }
                .onFailure { call.reject(it.message, it as? Exception) }
        }
    }

    @PluginMethod
    fun flushPosition(call: PluginCall) {
        val sent = PlayStates.flush(context, call.getString("bookId")!!)
        scope.launch {
            runCatching { sent.await() }
                .onSuccess { call.resolve() }
                .onFailure {
                    call.reject(it.message, if (it is IOException && it !is ServerApi.Failed) OFFLINE else null)
                }
        }
    }

    @PluginMethod
    fun flushPositions(call: PluginCall) {
        val sent = PlayStates.flushAll(context)
        scope.launch {
            runCatching { sent.await() }
                .onSuccess { call.resolve(JSObject().put("sent", it)) }
                .onFailure { call.reject(it.message) }
        }
    }

    @PluginMethod
    fun available(call: PluginCall) = onDisk(call) { JSObject().put("bytes", context.filesDir.usableSpace) }

    private companion object {
        const val DIR_TAG = "dir:"

        const val OFFLINE = "offline"
    }
}
