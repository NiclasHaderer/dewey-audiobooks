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

// The one player of the app, shared by the plugin the page drives and the service that shows it in the notification.
// ExoPlayer only takes calls on the thread it was built on, so everything here runs on the main thread.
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
            .build()

    val session = SessionPlayer(exo)

    var onChange: ((JSObject) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())

    // The page reads the position from the last change, and an <audio> element reports it about four times a second.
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

                // A finished file counts as paused, as it does for an <audio> element, so loading the next one with
                // autoplay starts it again.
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

                // A failed player stops, so the page shows it paused and play prepares it again.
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
        // A player that failed sits idle with its file and only plays again after it is prepared anew.
        val loaded = exo.playbackState != Player.STATE_IDLE
        if (loaded && exo.currentMediaItem?.localConfiguration?.uri?.toString() == uri) {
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

    // A file is one part of the book, but the notification shows the book. Its position is the file's shifted by where
    // the file starts in the page's timeline, and every seek and skip from it goes to the page, which knows the files.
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
                // Play on a finished book asks for the start of the file, which only the player knows, not the page.
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
                Player.COMMAND_SEEK_BACK -> onAction?.invoke("seekbackward", null)
                Player.COMMAND_SEEK_FORWARD -> onAction?.invoke("seekforward", null)
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                    onAction?.invoke("previoustrack", null)
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> onAction?.invoke("nexttrack", null)
                else -> onAction?.invoke("seekto", positionMs / 1000.0)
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
