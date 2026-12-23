package io.dewey.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.getcapacitor.JSObject
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

// The app's only player. The page controls it through AudioPlugin, and PlaybackService shows it in the notification.
// Only use it on the main thread, because that is the thread ExoPlayer is set up for.
class BookPlayer private constructor(
    context: Context,
) {
    private val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)

    val dataSources = DefaultDataSource.Factory(context, http)

    private val exo: ExoPlayer =
        ExoPlayer
            .Builder(context)
            .setLooper(Looper.getMainLooper())
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            ).setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(SKIP_BACK_MS)
            .setSeekForwardIncrementMs(SKIP_FORWARD_MS)
            .build()

    val session = SessionPlayer(exo)

    var onChange: ((JSObject) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())

    private val tick =
        object : Runnable {
            override fun run() {
                emit("timeupdate")
                if (exo.isPlaying) main.postDelayed(this, TICK_MS)
            }
        }

    init {
        exo.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) = emit(if (playWhenReady) "play" else "pause")

                // Pause when a file ends, like an <audio> element does. Loading the next file with autoplay then
                // starts playback again.
                override fun onPlaybackStateChanged(state: Int) {
                    if (state != Player.STATE_ENDED) return emit()
                    exo.playWhenReady = false
                    emit("ended")
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) emit("seeked")
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    main.removeCallbacks(tick)
                    if (isPlaying) main.postDelayed(tick, TICK_MS)
                    emit()
                }

                override fun onPlaybackParametersChanged(parameters: PlaybackParameters) = emit()

                override fun onVolumeChanged(volume: Float) = emit()

                override fun onPlayerError(error: PlaybackException) = emit("pause")
            },
        )
    }

    private fun emit(event: String? = null) {
        val duration = exo.duration
        val snapshot =
            JSObject()
                .put("paused", !exo.playWhenReady || exo.playerError != null)
                .put("loading", exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)
                .put("currentTime", exo.currentPosition / 1000.0)
                .put("duration", if (duration == C.TIME_UNSET) null else duration / 1000.0)
                .put("volume", exo.volume.toDouble())
                .put("speed", exo.playbackParameters.speed.toDouble())
        onChange?.invoke(JSObject().put("snapshot", snapshot).put("event", event))
    }

    fun authorize(header: String) {
        http.setDefaultRequestProperties(mapOf("Authorization" to header))
    }

    fun load(
        uri: String,
        seekMs: Long,
        autoplay: Boolean,
    ) {
        // After an error the player still has its file, but it is idle and has to be prepared again.
        val loaded = exo.playbackState != Player.STATE_IDLE
        if (loaded && exo.currentMediaItem
                ?.localConfiguration
                ?.uri
                ?.toString() == uri
        ) {
            exo.seekTo(seekMs)
            if (autoplay) exo.play()
            return
        }
        exo.setMediaItem(MediaItem.fromUri(uri), seekMs)
        exo.playWhenReady = autoplay
        exo.prepare()
    }

    fun unload() {
        exo.stop()
        exo.clearMediaItems()
        session.describe(null)
        session.place(null)
    }

    fun setPlaying(playing: Boolean) {
        if (playing && exo.playerError != null) exo.prepare()
        exo.playWhenReady = playing
    }

    fun seek(ms: Long) = exo.seekTo(ms)

    fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)

    fun setVolume(volume: Float) {
        exo.volume = volume
    }

    // The player as Android sees it, for the notification, the lock screen and headphone buttons. ExoPlayer only knows
    // the current file, but these show the same timeline as the page, which is the current chapter or the whole book.
    // The offset turns a position in the file into one on that timeline.
    //
    // Seeks and skips go to the page, because only the page knows which file to load for them.
    class SessionPlayer(
        private val exo: ExoPlayer,
    ) : ForwardingSimpleBasePlayer(exo) {
        var onAction: ((action: String, seekTime: Double?) -> Unit)? = null

        private var metadata: MediaMetadata? = null
        private var timeline: Timeline? = null

        private class Timeline(
            val durationMs: Long,
            val offsetMs: Long,
        )

        fun describe(metadata: MediaMetadata?) {
            this.metadata = metadata
            invalidateState()
        }

        fun place(timeline: JSObject?) {
            this.timeline =
                timeline?.let {
                    Timeline((it.getDouble("duration") * 1000).toLong(), (it.getDouble("offset") * 1000).toLong())
                }
            invalidateState()
        }

        override fun getState(): State {
            val state = super.getState()
            val commands =
                state.availableCommands
                    .buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_BACK,
                        Player.COMMAND_SEEK_FORWARD,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_STOP,
                    ).build()
            val builder = state.buildUpon().setAvailableCommands(commands)
            val timeline = timeline
            val index = state.currentMediaItemIndex
            if (state.playlist.isEmpty() || timeline == null) return builder.build()
            val item = state.playlist[index]
            val described =
                MediaItemData
                    .Builder(item.uid)
                    .setMediaItem(item.mediaItem)
                    .setMediaMetadata(metadata ?: item.mediaMetadata)
                    .setDurationUs(timeline.durationMs * 1000)
                    .setIsSeekable(true)
                    .build()
            return builder
                .setPlaylist(state.playlist.toMutableList().also { it[index] = described })
                .setContentPositionMs { exo.currentPosition + timeline.offsetMs }
                .setContentBufferedPositionMs { exo.bufferedPosition + timeline.offsetMs }
                .build()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
        ): ListenableFuture<*> {
            when (seekCommand) {
                // Pressing play on a finished book seeks to the start of the current file. The player can do that
                // itself.
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> {
                    return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
                }

                Player.COMMAND_SEEK_BACK -> {
                    onAction?.invoke("seekbackward", null)
                }

                Player.COMMAND_SEEK_FORWARD -> {
                    onAction?.invoke("seekforward", null)
                }

                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                    onAction?.invoke("previoustrack", null)
                }

                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                    onAction?.invoke("nexttrack", null)
                }

                else -> {
                    onAction?.invoke("seekto", positionMs / 1000.0)
                }
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            onAction?.invoke("stop", null)
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val TICK_MS = 250L

        // The page does the skipping, so these only tell Android how far it goes. Keep them in sync with SKIP_BACK and
        // SKIP_FORWARD in playback-actions.ts, and with the button icons and names in PlaybackService.
        private const val SKIP_BACK_MS = 15_000L
        private const val SKIP_FORWARD_MS = 30_000L

        private var instance: BookPlayer? = null

        fun get(context: Context) = instance ?: BookPlayer(context.applicationContext).also { instance = it }

        fun metadata(described: JSObject): MediaMetadata =
            MediaMetadata
                .Builder()
                .setTitle(described.getString("title"))
                .setArtist(described.getString("artist"))
                .setAlbumTitle(described.getString("album"))
                .setArtworkUri(described.getString("artwork")?.let(Uri::parse))
                .build()
    }
}
