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
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.getcapacitor.JSObject
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject

// The one player of the app, shared by the plugin the page drives and the service that shows it in the notification.
// It plays a whole book, moves through its files, keeps its progress and answers the notification, the lock screen and
// headphones by itself, because the page's JavaScript may be frozen or gone while the book plays. ExoPlayer only takes
// calls on the thread it was built on, so everything here runs on the main thread.
class BookPlayer private constructor(
    context: Context,
) {
    private val context = context.applicationContext

    // The player's own, apart from the page's stores, which it never reads.
    private val resumePoints = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    private val api = ServerApi(context)

    // The token renews while the book plays, so each request asks for the current one. Requests run on the player's
    // loader threads, where waiting for a renewal is fine.
    val dataSources =
        DefaultDataSource.Factory(
            context,
            ResolvingDataSource.Factory(DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)) { spec ->
                val authorization = spec.uri.takeIf { it.scheme?.startsWith("http") == true }?.let { api.authorization() }
                if (authorization == null) spec else spec.withAdditionalHeaders(mapOf("Authorization" to authorization))
            },
        )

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

    val session = SessionPlayer(exo, this)

    var onChange: ((JSObject) -> Unit)? = null

    var book: Book? = null
        private set

    private var sleep: Sleep? = null

    private val main = Handler(Looper.getMainLooper())

    class Track(
        val uri: String,
        val durationMs: Long,
    )

    class Chapter(
        val startMs: Long,
        val endMs: Long,
        val title: String,
    )

    class Book(
        val json: JSONObject,
    ) {
        val libraryId: String = json.getString("libraryId")
        val id: String = json.getString("id")
        val title: String = json.getString("title")
        val artist: String = json.getString("artist")
        val artwork: String? = json.optString("artwork").takeIf { it.isNotEmpty() }
        val skipBackMs = json.getLong("skipBackMs")
        val skipForwardMs = json.getLong("skipForwardMs")
        val restartMs = json.getLong("restartMs")
        val tracks = objects(json.getJSONArray("tracks")).map { Track(it.getString("uri"), it.getLong("durationMs")) }
        val chapters =
            objects(json.getJSONArray("chapters")).map { Chapter(it.getLong("startMs"), it.getLong("endMs"), it.getString("title")) }
        val durationMs = tracks.sumOf { it.durationMs }
        val ref = PlayStates.Ref(libraryId, id)

        fun trackStartMs(index: Int) = tracks.take(index).sumOf { it.durationMs }

        fun locateTrack(positionMs: Long): Pair<Int, Long> {
            var index = 0
            while (index < tracks.size - 1 && trackStartMs(index + 1) <= positionMs) index++
            return index to (positionMs.coerceAtLeast(0) - trackStartMs(index))
        }

        fun chapterAt(positionMs: Long): Int {
            var index = 0
            while (index < chapters.size - 1 && chapters[index + 1].startMs <= positionMs) index++
            return index
        }

        private fun objects(array: JSONArray) = (0 until array.length()).map(array::getJSONObject)
    }

    // Asleep at a time, at the end of the chapter, or both, whichever comes first.
    private class Sleep(
        val endsAt: Long?,
        val afterChapter: Boolean,
    )

    private val tick =
        object : Runnable {
            private var lastMs: Long? = null

            override fun run() {
                val positionMs = positionMs()
                sleepAtChapterEnd(lastMs, positionMs)
                lastMs = positionMs.takeIf { exo.isPlaying }
                emit()
                if (exo.isPlaying) main.postDelayed(this, TICK_MS)
            }
        }

    private val persistWhilePlaying =
        object : Runnable {
            override fun run() {
                persist()
                if (exo.isPlaying) main.postDelayed(this, PERSIST_MS)
            }
        }

    private val sleepTimer = Runnable { fallAsleep() }

    init {
        exo.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    if (!playWhenReady) persist()
                    emit(if (playWhenReady) "play" else "pause")
                }

                // The end of the last file is the end of the book, which counts as paused, as it does for an <audio>
                // element, so play starts it again.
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
                    if (reason != Player.DISCONTINUITY_REASON_SEEK) return emit()
                    persist()
                    emit("seeked")
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    main.removeCallbacks(tick)
                    main.removeCallbacks(persistWhilePlaying)
                    if (isPlaying) {
                        main.postDelayed(tick, TICK_MS)
                        main.postDelayed(persistWhilePlaying, PERSIST_MS)
                    }
                    emit()
                }

                override fun onPlaybackParametersChanged(parameters: PlaybackParameters) = emit()

                override fun onVolumeChanged(volume: Float) = emit()

                override fun onPlayerError(error: PlaybackException) = emit("pause")
            },
        )
    }

    fun positionMs(): Long = book?.let { it.trackStartMs(exo.currentMediaItemIndex) + exo.currentPosition } ?: 0

    fun snapshot(): JSObject =
        JSObject()
            .put("libraryId", book?.libraryId)
            .put("bookId", book?.id)
            .put("positionMs", positionMs())
            .put("paused", !exo.playWhenReady || exo.playerError != null)
            .put("loading", exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)
            .put("volume", exo.volume.toDouble())
            .put("speed", exo.playbackParameters.speed.toDouble())
            .put("asleepAt", sleep?.endsAt)
            .put("asleepAfterChapter", sleep?.afterChapter ?: false)

    private fun emit(event: String? = null) {
        onChange?.invoke(JSObject().put("snapshot", snapshot()).put("event", event))
        session.refresh()
    }

    // The whole book, so resumeStored can load it again without a page.
    private fun keepResumePoint() {
        val playing = book ?: return
        val resume = JSONObject().put("positionMs", positionMs()).put("book", playing.json)
        resumePoints.edit().putString(RESUME, resume.toString()).apply()
    }

    // The resume point and the server's copy both follow the position, so a page that starts later, or another
    // device, picks the book up where it is.
    private fun persist() {
        val playing = book ?: return
        keepResumePoint()
        PlayStates.setPosition(context, playing.ref, positionMs()).whenComplete { outcome, _ ->
            main.post {
                onChange?.invoke(JSObject().put("snapshot", snapshot()).put("event", "progress").put("progress", outcome))
            }
        }
    }

    fun load(
        json: JSONObject,
        positionMs: Long,
        autoplay: Boolean,
    ) {
        val next = Book(json)
        if (book?.id != next.id) persist()
        book = next
        val (index, offsetMs) = next.locateTrack(positionMs)
        exo.setMediaItems(next.tracks.map { MediaItem.fromUri(it.uri) }, index, offsetMs)
        exo.playWhenReady = autoplay
        exo.prepare()
        session.describe()
        // A freshly started book has no stored progress yet, so it is missing from continue listening until the server
        // has seen it once. A book only brought back, paused, leaves the server's copy alone, which may have been marked
        // finished since.
        if (autoplay) persist() else keepResumePoint()
    }

    // After Android ended the app, the page that starts next, headphones and the system's media controls all find the
    // book where it was, and no page may be there to load it.
    fun resumeStored(): Boolean {
        if (book != null) return true
        val resume = resumePoints.getString(RESUME, null)?.let(::JSONObject) ?: return false
        load(resume.getJSONObject("book"), resume.getLong("positionMs"), autoplay = false)
        return true
    }

    // Without sync the stored position stays untouched. The server derives the finished flag from the position, so a
    // write here would undo a mark as finished for the same book.
    fun unload(sync: Boolean) {
        if (sync) persist()
        book = null
        sleep = null
        main.removeCallbacks(sleepTimer)
        exo.stop()
        exo.clearMediaItems()
        resumePoints.edit().remove(RESUME).apply()
        session.describe()
        emit("stopped")
    }

    fun setPlaying(playing: Boolean) {
        if (playing && exo.playerError != null) exo.prepare()
        if (playing && exo.playbackState == Player.STATE_ENDED) seek(0)
        exo.playWhenReady = playing
    }

    fun seek(positionMs: Long) {
        val playing = book ?: return
        val (index, offsetMs) = playing.locateTrack(positionMs.coerceIn(0, playing.durationMs))
        exo.seekTo(index, offsetMs)
    }

    fun skip(byMs: Long) = seek(positionMs() + byMs)

    fun nextChapter() {
        val playing = book ?: return
        playing.chapters.getOrNull(playing.chapterAt(positionMs()) + 1)?.let { seek(it.startMs) }
    }

    // Previous restarts the chapter, or goes back one when the current one has barely started.
    fun previousChapter() {
        val playing = book ?: return
        val positionMs = positionMs()
        val index = playing.chapterAt(positionMs)
        val chapter = playing.chapters.getOrNull(index) ?: return
        if (positionMs - chapter.startMs > playing.restartMs) return seek(chapter.startMs)
        playing.chapters.getOrNull(index - 1)?.let { seek(it.startMs) }
    }

    fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)

    fun setVolume(volume: Float) {
        exo.volume = volume
    }

    fun sleep(
        endsAt: Long?,
        afterChapter: Boolean,
    ) {
        main.removeCallbacks(sleepTimer)
        sleep = if (endsAt == null && !afterChapter) null else Sleep(endsAt, afterChapter)
        endsAt?.let { main.postDelayed(sleepTimer, (it - System.currentTimeMillis()).coerceAtLeast(0)) }
        emit()
    }

    private fun fallAsleep() {
        sleep(null, false)
        exo.playWhenReady = false
    }

    // The position grows by a fraction of a second between ticks while playing, more only for a seek. A seek past the
    // end of the chapter is not the chapter running out, so the sleep then waits for the end of the new one.
    private fun sleepAtChapterEnd(
        lastMs: Long?,
        positionMs: Long,
    ) {
        val playing = book ?: return
        if (sleep?.afterChapter != true || lastMs == null) return
        val step = positionMs - lastMs
        if (step <= 0 || step > NATURAL_STEP_MS) return
        if (playing.chapterAt(positionMs) != playing.chapterAt(lastMs)) fallAsleep()
    }

    // The notification shows the book as one item: the playing chapter, or with the whole book progress setting, the
    // whole book, and every seek and skip from it goes through the book's own timeline.
    class SessionPlayer(
        private val exo: ExoPlayer,
        private val player: BookPlayer,
    ) : ForwardingSimpleBasePlayer(exo) {
        private data class Span(
            val chapter: Int,
            val startMs: Long,
            val durationMs: Long,
            val title: String?,
        )

        private var described: Span? = null

        fun describe() = invalidateState()

        // A new chapter changes what the notification shows, which only the position tells.
        fun refresh() {
            if (span() != described) invalidateState()
        }

        private fun span(): Span? {
            val book = player.book ?: return null
            val index = book.chapterAt(player.positionMs())
            val chapter = book.chapters.getOrNull(index)
            if (wholeBook(player.context) || chapter == null) return Span(index, 0, book.durationMs, chapter?.title)
            return Span(index, chapter.startMs, chapter.endMs - chapter.startMs, chapter.title)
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
            val book = player.book
            val span = span()
            described = span
            if (state.playlist.isEmpty() || book == null || span == null) return builder.build()
            val metadata =
                MediaMetadata
                    .Builder()
                    .setTitle(span.title ?: book.title)
                    .setArtist(book.artist)
                    .setAlbumTitle(book.title)
                    .setArtworkUri(book.artwork?.let(Uri::parse))
                    .build()
            val item =
                MediaItemData
                    .Builder(book.id)
                    .setMediaItem(MediaItem.Builder().setMediaId(book.id).setMediaMetadata(metadata).build())
                    .setMediaMetadata(metadata)
                    .setDurationUs(span.durationMs * 1000)
                    .setIsSeekable(true)
                    .build()
            // Media3 drops next, and previous near the start, unless an item comes after or before the playing one. So
            // the neighbouring chapters stand around it, and handleSeek moves through the chapters.
            val before = listOfNotNull(book.chapters.getOrNull(span.chapter - 1)?.let { neighbour(book, "previous") })
            val after = listOfNotNull(book.chapters.getOrNull(span.chapter + 1)?.let { neighbour(book, "next") })
            return builder
                .setPlaylist(before + item + after)
                .setCurrentMediaItemIndex(before.size)
                .setSeekBackIncrementMs(book.skipBackMs)
                .setSeekForwardIncrementMs(book.skipForwardMs)
                .setContentPositionMs { (player.positionMs() - span.startMs).coerceIn(0, span.durationMs) }
                .setContentBufferedPositionMs {
                    (book.trackStartMs(exo.currentMediaItemIndex) + exo.bufferedPosition - span.startMs).coerceIn(0, span.durationMs)
                }.build()
        }

        private fun neighbour(
            book: Book,
            side: String,
        ) = MediaItemData
            .Builder("${book.id}/$side")
            .setMediaItem(MediaItem.Builder().setMediaId("${book.id}/$side").build())
            .build()

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
        ): ListenableFuture<*> {
            val book = player.book ?: return Futures.immediateVoidFuture()
            when (seekCommand) {
                Player.COMMAND_SEEK_BACK -> player.skip(-book.skipBackMs)
                Player.COMMAND_SEEK_FORWARD -> player.skip(book.skipForwardMs)
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> player.previousChapter()
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> player.nextChapter()
                // Play on a finished book asks for its start.
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> player.seek(0)
                else -> player.seek((span()?.startMs ?: 0) + positionMs)
            }
            return Futures.immediateVoidFuture()
        }

        // Only the page and resumeStored choose the book, as the files come from the book's record. A controller that sets
        // items, as the session does with the ones playback resumption returns, keeps the loaded book.
        override fun handleSetMediaItems(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<*> = Futures.immediateVoidFuture()

        override fun handleStop(): ListenableFuture<*> {
            player.unload(sync = true)
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val TICK_MS = 250L
        private const val PERSIST_MS = 15_000L
        private const val NATURAL_STEP_MS = 5_000L
        private const val RESUME = "resume"

        private var instance: BookPlayer? = null

        fun get(context: Context) = instance ?: BookPlayer(context.applicationContext).also { instance = it }

        private fun wholeBook(context: Context) =
            AppStore.state(context, AppStore.APP_SETTINGS)?.optJSONObject("settings")?.optBoolean("wholeBookProgress") ?: false
    }
}
