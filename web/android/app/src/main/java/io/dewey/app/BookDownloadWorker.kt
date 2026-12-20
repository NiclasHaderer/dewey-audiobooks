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

// Runs one book's download in WorkManager, so it carries on when the app is closed and resumes after the process was
// killed or the network dropped. What is already on disk is kept, so a retry only fetches the rest. Only network and
// disk errors and an expired session are retried. Anything else, such as a track the server no longer has, fails the
// download for good.
class BookDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val dir = BookFolders.folder(applicationContext, inputData.getString(DIR)!!)
    private val notificationId = dir.name.hashCode()

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            // Only cancelling takes the job away, and that tells the page itself.
            val job = runCatching { BookFolders.readJob(dir) }.getOrNull() ?: return@withContext Result.failure()
            try {
                download(job)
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

    private suspend fun download(job: BookFolders.Job) {
        var downloaded = job.downloaded(dir)
        var reported = downloaded.toFloat() / job.total
        report(job, reported)
        for (file in job.files) {
            val target = BookFolders.file(dir, file.name)
            if (target.length() > file.size) target.delete()
            if (target.length() == file.size) continue
            fetch(job, file.url, target) { bytes ->
                downloaded += bytes
                val progress = downloaded.toFloat() / job.total
                if (progress - reported >= PROGRESS_STEP) {
                    reported = progress
                    report(job, progress)
                }
            }
        }
        // A cancel deletes the folder without waiting for this run to stop, so it must not write the record after.
        currentCoroutineContext().ensureActive()
        BookFolders.writeRecord(dir, job.record)
        File(dir, BookFolders.JOB).delete()
        BookFolders.emitOutcome(dir.name, "ready", record = job.record)
    }

    private suspend fun report(
        job: BookFolders.Job,
        progress: Float,
    ) {
        showNotification(job.title, progress)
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
        job: BookFolders.Job,
        url: String,
        target: File,
        onBytes: suspend (Long) -> Unit,
    ) {
        val have = target.length()
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Authorization", job.authorization)
        if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
        try {
            val status = connection.responseCode
            when (status) {
                // The worker cannot renew the token itself, so with the app closed a download has one access token
                // lifetime, a day, to finish. After that it waits until the page opens again and hands every running
                // download the renewed token. Logging out removes the download.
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
        // Below default importance, or marked silent, Android files the download under silent notifications, without a
        // status bar icon.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) },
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
