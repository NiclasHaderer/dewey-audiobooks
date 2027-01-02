package io.dewey.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import java.util.concurrent.TimeUnit

// Starts and stops downloads and knows what each one waits for. WorkManager decides when they run, and
// BookDownloadWorker does the work. A download goes by the name of its book's folder.
class Downloads(
    private val context: Context,
) {
    @Serializable
    class Progress(
        val dir: String,
        val progress: Float,
        val waiting: String? = null,
    )

    @Serializable
    class Running(
        val dir: String,
        val record: String,
        val progress: Float,
        val waiting: String? = null,
    )

    private enum class Network { METERED, UNMETERED }

    private val work = WorkManager.getInstance(context)

    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun start(
        name: String,
        wifiOnly: Boolean,
    ) = enqueue(name, ExistingWorkPolicy.KEEP, wifiOnly)

    // Each download continues where it was, and the one that had its turn goes first.
    fun restartAll(wifiOnly: Boolean) {
        for ((name) in unfinished().sortedByDescending { (_, info) -> hasTurn(info) }) {
            enqueue(name, ExistingWorkPolicy.REPLACE, wifiOnly)
        }
    }

    // After many failed tries the next one can be far away.
    fun retryNow() {
        for ((name, info) in unfinished().filter { (_, info) -> waitsToRetry(info) }) {
            enqueue(name, ExistingWorkPolicy.REPLACE, BookDownloadWorker.WIFI_TAG in info.tags)
        }
    }

    fun cancel(name: String) {
        work.cancelUniqueWork(name).result.get()
    }

    fun cancelAll() {
        work.cancelAllWorkByTag(TAG).result.get()
    }

    fun unfinishedNames(): Set<String> = unfinished().map { it.first }.toSet()

    // Also lists the downloads that failed, which stay until the page removes them.
    fun running(): List<Running> {
        val infos = unfinished().toMap()
        val network = currentNetwork()
        return BookFolders.all(context).mapNotNull { dir ->
            val request = BookFolders.readRequest(dir) ?: return@mapNotNull null
            val info = infos[dir.name]
            if (info == null && request.error == null) return@mapNotNull null
            Running(dir.name, request.record, request.progress(dir), info?.let { waitingFor(it, network) })
        }
    }

    // A download that waits has no run that could report it.
    fun waiting(): Flow<List<Progress>> =
        combine(work.getWorkInfosByTagFlow(TAG), networks()) { infos, network ->
            unfinishedIn(infos).mapNotNull { (name, info) ->
                val dir = BookFolders.folder(context, name)
                BookFolders.readRequest(dir)?.let { Progress(name, it.progress(dir), waitingFor(info, network)) }
            }
        }

    // WorkManager only knows when a download has ended. Its folder tells how.
    suspend fun awaitEnd(name: String) {
        work.getWorkInfosForUniqueWorkFlow(name).first { infos -> infos.all { it.state.isFinished } }
    }

    // Waits until WorkManager has the work, so a call that comes next finds it.
    private fun enqueue(
        name: String,
        policy: ExistingWorkPolicy,
        wifiOnly: Boolean,
    ) {
        val request =
            OneTimeWorkRequestBuilder<BookDownloadWorker>()
                .setInputData(workDataOf(BookDownloadWorker.DIR to name))
                .setConstraints(constraints(wifiOnly))
                // Linear, because exponential waits grow to hours, and the server can be back within reach long before.
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .addTag(TAG)
                .addTag(DIR_TAG + name)
                .apply { if (wifiOnly) addTag(BookDownloadWorker.WIFI_TAG) }
                .build()
        work.enqueueUniqueWork(name, policy, request).result.get()
    }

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

    private fun unfinished() = unfinishedIn(work.getWorkInfosByTag(TAG).get())

    private fun unfinishedIn(infos: List<WorkInfo>): List<Pair<String, WorkInfo>> =
        infos.filter { !it.state.isFinished }.mapNotNull { info ->
            info.tags
                .firstOrNull { it.startsWith(DIR_TAG) }
                ?.removePrefix(DIR_TAG)
                ?.let { it to info }
        }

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

    companion object {
        private const val TAG = "book-download"
        private const val DIR_TAG = "dir:"

        // Where a running download reports to. Set while the app's page is open, and the worker also runs without it.
        @Volatile
        var onProgress: ((Progress) -> Unit)? = null
    }
}
