package io.dewey.app

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import java.io.File
import java.time.Duration

// Where the audio of a book comes from: its download, what was streamed before, or the server.
class BookAudio(
    private val context: Context,
) {
    // A stalled stream is tried again, so it gives up on a silent server sooner than other requests do.
    private val http =
        OkHttpDataSource.Factory(
            ServerApi(context)
                .client
                .newBuilder()
                .readTimeout(Duration.ofSeconds(8))
                .build(),
        )

    // Keeps what was streamed, so skipping back or listening again does not fetch it a second time. Unlike a download,
    // Android may clear it when space runs low.
    private val streamed =
        SimpleCache(
            File(context.cacheDir, "streamed"),
            LeastRecentlyUsedCacheEvictor(STREAM_CACHE_BYTES),
            StandaloneDatabaseProvider(context),
        )

    private val streamOrFile =
        DefaultDataSource.Factory(
            context,
            CacheDataSource
                .Factory()
                .setCache(streamed)
                .setUpstreamDataSourceFactory(http)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR),
        )

    // The player only knows the server's addresses. Each time it opens one, also to retry a lost connection, it takes
    // the downloaded file if there is one, so downloads can come and go while a book plays.
    val dataSources =
        ResolvingDataSource.Factory(streamOrFile) { spec ->
            val file = spec.uri.lastPathSegment?.let { BookFolders.findFile(BookFolders.root(context), it) }
            if (file == null) spec else spec.withUri(Uri.fromFile(file))
        }

    // An MP3 without a seek table can only be seeked by assuming a constant bitrate. Otherwise resuming it or skipping
    // in it starts the file over.
    private val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)

    // Speech needs little data, so minutes of it fit in a few megabytes, and that rides out a lost connection.
    private val buffering =
        DefaultLoadControl
            .Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            ).build()

    fun createPlayer(wasReady: () -> Boolean): ExoPlayer =
        ExoPlayer
            .Builder(context)
            .setLooper(Looper.getMainLooper())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSources, extractors)
                    .setLoadErrorHandlingPolicy(StreamRetries(wasReady)),
            ).setLoadControl(buffering)
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            ).setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

    private companion object {
        const val MIN_BUFFER_MS = 120_000
        const val MAX_BUFFER_MS = 240_000
        const val STREAM_CACHE_BYTES = 256L * 1024 * 1024
    }
}
