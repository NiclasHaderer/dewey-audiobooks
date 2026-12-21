package io.dewey.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// Downloads one book. WorkManager keeps this running when the app is closed, and restarts it after a crash or a lost
// connection. A retry keeps what is already on disk and only fetches the rest.
//
// Network errors, disk errors and an expired session are retried. Any other error ends the download, for example when
// the server no longer has a track.
class BookDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val dir = BookFolders.folder(applicationContext, inputData.getString(DIR)!!)
    private val notificationId = dir.name.hashCode()

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            // Only cancelling takes the request away, and that tells the page itself.
            val request =
                runCatching { BookFolders.readRequest(dir) }.getOrNull() ?: return@withContext Result.failure()
            try {
                download(request)
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Result.retry()
            } catch (e: Exception) {
                BookFolders.emitOutcome(dir.name, "failed", e.message)
                Result.failure()
            }
        }

    private suspend fun download(request: BookFolders.DownloadRequest) {
        val total = request.total
        var downloaded = request.downloaded(dir)
        var reported = downloaded.toFloat() / total
        report(request, reported)
        for (file in request.files) {
            val target = BookFolders.file(dir, file.name)
            if (target.length() > file.size) target.delete()
            if (target.length() == file.size) continue
            fetch(request, file.url, target) { bytes ->
                downloaded += bytes
                val progress = downloaded.toFloat() / total
                if (progress - reported >= PROGRESS_STEP) {
                    reported = progress
                    report(request, progress)
                }
            }
        }
        // A cancel deletes the folder without waiting for this run to stop, so it must not write the record after.
        currentCoroutineContext().ensureActive()
        BookFolders.writeRecord(dir, request.record)
        File(dir, BookFolders.REQUEST).delete()
        BookFolders.emitOutcome(dir.name, "ready", record = request.record)
    }

    private suspend fun report(
        request: BookFolders.DownloadRequest,
        progress: Float,
    ) {
        showNotification(request.title, progress)
        BookFolders.emitProgress(dir.name, progress)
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
        request: BookFolders.DownloadRequest,
        url: String,
        target: File,
        onBytes: suspend (Long) -> Unit,
    ) {
        val have = target.length()
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        ServerApi(applicationContext).authorization()?.let { connection.setRequestProperty("Authorization", it) }
        if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
        try {
            val status = connection.responseCode
            when (status) {
                // The token renews before it expires, so this is a session the server ended, and the download waits for
                // the next login. Logging out removes it.
                HttpURLConnection.HTTP_UNAUTHORIZED -> throw IOException("The session expired")

                in 400..499 -> throw DownloadFailed("The server answered with $status")

                !in 200..299 -> throw IOException("The server answered with $status")
            }
            val append = status == HttpURLConnection.HTTP_PARTIAL
            if (!append) onBytes(-have)
            connection.inputStream.use { input ->
                FileOutputStream(target, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
        } finally {
            connection.disconnect()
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

    private class DownloadFailed(
        message: String,
    ) : Exception(message)

    companion object {
        const val DIR = "dir"
        const val TAG = "book-download"
        private const val CHANNEL = "book-downloads"
        private const val PROGRESS_STEP = 0.01f
        private const val TIMEOUT_MS = 30_000
    }
}
