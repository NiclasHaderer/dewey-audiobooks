package io.dewey.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection

// Downloads one book. WorkManager keeps this running when the app is closed, and restarts it after a crash or a lost
// connection. A retry keeps what is already on disk and only fetches the rest.
//
// Problems that can pass on their own are retried, such as a lost connection or an expired session. Any other error
// ends the download, for example when the server no longer has a track or the phone is full.
class BookDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val dir = BookFolders.folder(applicationContext, inputData.getString(DIR)!!)
    private val notificationId = dir.name.hashCode()
    private val client = ServerApi(applicationContext).client

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            // Missing after a cancel, or when the app was killed right after the download finished.
            val request =
                runCatching { BookFolders.readRequest(dir) }.getOrNull() ?: return@withContext Result.failure()
            // Before the turn comes, because Android stops work without a notification after ten minutes.
            showNotification(request.title, request.downloaded(dir).toFloat() / request.total)
            // WorkManager keeps the value of a run it stopped.
            setProgress(workDataOf(HAS_TURN to false))
            turn.withLock {
                setProgress(workDataOf(HAS_TURN to true))
                try {
                    if (WIFI_TAG in tags && isMetered()) return@withContext Result.retry()
                    download(request)
                    Result.success()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A cancel also surfaces as a closed connection or a missing folder.
                    currentCoroutineContext().ensureActive()
                    when {
                        e is DownloadFailed -> {
                            fail(e.message!!)
                        }

                        isDiskFull(e) -> {
                            deleteFiles(request)
                            fail(NO_SPACE)
                        }

                        e is IOException -> {
                            Result.retry()
                        }

                        else -> {
                            fail(e.message ?: e.toString())
                        }
                    }
                }
            }
        }

    // A full phone cannot store the error either until the space of the deleted files is free, so it is tried again.
    private fun fail(error: String): Result =
        try {
            BookFolders.writeError(dir, error)
            Result.failure()
        } catch (e: IOException) {
            Result.retry()
        }

    private fun deleteFiles(request: BookFolders.DownloadRequest) =
        request.files.forEach { BookFolders.file(dir, it.name).delete() }

    // Before Android 11, WorkManager starts the work as soon as there is any unmetered network, even one Android does
    // not use because it has no internet access.
    private fun isMetered() =
        applicationContext.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private suspend fun download(request: BookFolders.DownloadRequest) {
        var downloaded = request.downloaded(dir)
        if (dir.usableSpace < request.total - downloaded) {
            deleteFiles(request)
            throw DownloadFailed(NO_SPACE)
        }
        var reported = downloaded.toFloat() / request.total
        report(request, reported)
        for (file in request.files) {
            val target = BookFolders.file(dir, file.name)
            if (target.length() != file.size) {
                fetch(file.url, target) { bytes ->
                    downloaded += bytes
                    val progress = downloaded.toFloat() / request.total
                    if (progress - reported >= PROGRESS_STEP) {
                        reported = progress
                        report(request, progress)
                    }
                }
            }
            if (target.length() != file.size) throw DownloadFailed(CHANGED)
        }
        // A cancel deletes the folder without waiting for this run to stop, so it must not write the record after.
        currentCoroutineContext().ensureActive()
        BookFolders.writeRecord(dir, request.record)
        File(dir, BookFolders.REQUEST).delete()
        BookPlayer.downloaded(JSONObject(request.record).getJSONObject("book").getString("id"))
    }

    private suspend fun report(
        request: BookFolders.DownloadRequest,
        progress: Float,
    ) {
        showNotification(request.title, progress)
        BookFolders.onProgress?.invoke(dir.name, progress)
    }

    // Android 12 and later refuse to start a foreground service from the background, which is where a retry after the
    // app was closed runs. The download then goes on as ordinary work, without its notification.
    private suspend fun showNotification(
        title: String,
        progress: Float,
    ) {
        try {
            setForeground(foregroundInfo(title, progress))
        } catch (e: IllegalStateException) {
            if (e is CancellationException) throw e
        }
    }

    // Continues a file a killed or retried run left halfway. A server that ignores the range sends it whole, and the
    // part already counted is taken back.
    private suspend fun fetch(
        url: String,
        target: File,
        onBytes: suspend (Long) -> Unit,
    ) = coroutineScope {
        val have = target.length()
        val request = Request.Builder().url(url)
        if (have > 0) request.header("Range", "bytes=$have-")
        val call = client.newCall(request.build())
        // A blocked read does not notice a cancel, and would hold up the next download until it times out.
        val cancelCall =
            launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
        try {
            call.execute().use { response ->
                val status = response.code
                when {
                    status == RANGE_NOT_SATISFIABLE -> throw DownloadFailed(CHANGED)
                    isTemporary(status) -> throw IOException("The server answered with $status")
                    !response.isSuccessful -> throw DownloadFailed("The server answered with $status")
                }
                // The login page of a public Wi-Fi can also answer in the server's place.
                if (response.body.contentType()?.subtype == "html") throw IOException("Got a web page")
                val append = status == HttpURLConnection.HTTP_PARTIAL
                if (!append) onBytes(-have)
                val input = response.body.byteStream()
                FileOutputStream(target, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                    // The record is synced too, and must not outlive the files it lists after a power loss.
                    output.fd.sync()
                }
            }
        } finally {
            cancelCall.cancel()
        }
    }

    private fun foregroundInfo(
        title: String,
        progress: Float,
    ): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
            },
        )
        val notification =
            NotificationCompat
                .Builder(applicationContext, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setProgress(100, (progress * 100).toInt(), false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun isDiskFull(error: Throwable) =
        generateSequence(error) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

    private class DownloadFailed(
        message: String,
    ) : Exception(message)

    companion object {
        const val DIR = "dir"
        const val TAG = "book-download"

        const val WIFI_TAG = "wifi-only"

        // Whether this run has its turn. Until then WorkManager calls it running, but it waits for another book.
        const val HAS_TURN = "hasTurn"

        private const val CHANNEL = "book-downloads"
        private const val PROGRESS_STEP = 0.01f
        private const val RANGE_NOT_SATISFIABLE = 416
        private const val NO_SPACE = "There is not enough space on this phone"
        private const val CHANGED = "A file has changed on the server. Scan the library, then download the book again"

        // One book at a time, so the first one is ready sooner. It also makes a restarted download wait until the run
        // it replaces has stopped writing to the same files.
        private val turn = Mutex()

        // A redirect usually comes from the login page of a public Wi-Fi, because the server itself sends none. Those
        // above 500 come from a proxy whose server is down.
        fun isTemporary(status: Int) = status in 300..399 || status in setOf(401, 408, 429) || status > 500
    }
}
