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
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.getcapacitor.JSObject
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Plays a book without needing the page, which Android may freeze or end at any time. ExoPlayer only takes calls on the
// thread it was built on, so everything here runs on the main thread.
class BookPlayer private constructor(
    context: Context,
) {
    private val context = context.applicationContext

    private val resumePoints = resumePoints(context)

    private val api = ServerApi(context)

    // The token renews while the book plays, so each request asks for the current one. Requests run on the player's
    // loader threads, where waiting for a renewal is fine.
    private val http =
        ResolvingDataSource.Factory(DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)) { spec ->
            val authorization = spec.uri.takeIf { it.scheme?.startsWith("http") == true }?.let { api.authorization() }
            if (authorization == null) spec else spec.withAdditionalHeaders(mapOf("Authorization" to authorization))
        }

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

    private val exo: ExoPlayer =
        ExoPlayer
            .Builder(context)
            .setLooper(Looper.getMainLooper())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSources, extractors)
                    .setLoadErrorHandlingPolicy(StreamRetries { wasReady }),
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

    val session = SessionPlayer(exo, this)

    var onChange: ((JSObject) -> Unit)? = null

    var book: Book? = null
        private set

    private var sleep: Sleep? = null

    // When the paused book was last heard. A seek clears it, because the listener picked that place.
    private var pausedAt: Long? = null

    // Whether anything played since play was last pressed. A play that only failed to connect is not a new pause.
    private var heard = false

    // Whether the book played to its end, which the player itself forgets once its tracks are set again.
    private var ended = false

    // Whether the loaded book was ready to play at least once. StreamRetries reads this on ExoPlayer's playback thread.
    @Volatile
    private var wasReady = false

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
        val tracks =
            objects(json.getJSONArray("tracks")).map { Track(it.getString("uri"), it.getLong("durationMs")) }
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
                private var wasPlaying = false

                // Media3 also calls this when only the reason changes, such as a pause after unplugged headphones
                // already paused the book.
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    if (playWhenReady == wasPlaying) return
                    wasPlaying = playWhenReady
                    if (playWhenReady) {
                        heard = false
                        if (ended) seek(0) else rewindAfterPause()
                    } else {
                        if (heard) pausedAt = System.currentTimeMillis()
                        persist()
                    }
                    emit(if (playWhenReady) "play" else "pause")
                }

                // The end of the last file is the end of the book, which counts as paused, as it does for an <audio>
                // element, so play starts it again.
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) wasReady = true
                    if (state != Player.STATE_ENDED) return emit()
                    ended = true
                    exo.playWhenReady = false
                    emit("ended")
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason != Player.DISCONTINUITY_REASON_SEEK) return emit()
                    pausedAt = null
                    ended = false
                    persist()
                    emit("seeked")
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    main.removeCallbacks(tick)
                    main.removeCallbacks(persistWhilePlaying)
                    // The rewind on play can already have stopped the player to load again when this arrives.
                    if (exo.isPlaying) heard = true
                    if (isPlaying) {
                        main.postDelayed(tick, TICK_MS)
                        main.postDelayed(persistWhilePlaying, PERSIST_MS)
                    }
                    emit()
                }

                override fun onPlaybackParametersChanged(parameters: PlaybackParameters) = emit()

                override fun onVolumeChanged(volume: Float) = emit()

                // Media3 leaves a failed player set to play, so it would start by itself once it is prepared again.
                override fun onPlayerError(error: PlaybackException) {
                    exo.playWhenReady = false
                }
            },
        )
    }

    // Opens the current track anew. One that already streams would otherwise do so to its end, which can be hours.
    private fun reopen() {
        val items = List(exo.mediaItemCount, exo::getMediaItemAt)
        exo.setMediaItems(items, exo.currentMediaItemIndex, exo.currentPosition)
        exo.prepare()
    }

    // After a long break, a story is hard to pick up mid-sentence, so playing again starts a little earlier.
    private fun rewindAfterPause() {
        val since = pausedAt ?: return
        val rewindMs = rewindAfterPauseMs(System.currentTimeMillis() - since)
        if (rewindMs > 0) skip(-rewindMs)
    }

    fun positionMs(): Long = book?.let { it.trackStartMs(exo.currentMediaItemIndex) + exo.currentPosition } ?: 0

    val pageBook: JSONObject? get() = book?.json?.optJSONObject("pageBook")

    fun snapshot(): JSObject =
        JSObject()
            .put("positionMs", positionMs())
            .put("paused", !exo.playWhenReady)
            .put("loading", exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)
            .put("volume", exo.volume.toDouble())
            .put("speed", exo.playbackParameters.speed.toDouble())
            .put("asleepAt", sleep?.endsAt)
            .put("asleepAfterChapter", sleep?.afterChapter ?: false)

    private fun emit(event: String? = null) {
        onChange?.invoke(JSObject().put("snapshot", snapshot()).put("event", event))
        session.refresh()
    }

    private fun keepResumePoint() {
        val playing = book ?: return
        // While playing, now is when the book was last heard, which is what a process that dies mid-play rewinds from.
        val heardAt = if (exo.playWhenReady) System.currentTimeMillis() else pausedAt
        val resume =
            JSONObject()
                .put("positionMs", positionMs())
                .put("pausedAt", heardAt)
                .put("ended", ended)
                .put("book", playing.json)
        resumePoints.edit().putString(RESUME, resume.toString()).apply()
    }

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
        pausedAt: Long? = null,
        ended: Boolean = false,
    ) {
        val next = Book(json)
        if (book?.id != next.id) persist()
        book = next
        heard = false
        this.pausedAt = pausedAt
        this.ended = ended
        val (index, offsetMs) = next.locateTrack(positionMs)
        exo.setMediaItems(next.tracks.map { MediaItem.fromUri(it.uri) }, index, offsetMs)
        // Reset after the old book is replaced, so its retries do not end early and fail the new one.
        wasReady = false
        exo.playWhenReady = autoplay
        exo.prepare()
        session.describe()
        // A freshly started book has no stored progress yet, so it is missing from continue listening until the server
        // has seen it once. A book only brought back, paused, leaves the server's copy alone, which may have been marked
        // finished since.
        if (autoplay) persist() else keepResumePoint()
    }

    fun resumeStored(): Boolean {
        if (book != null) return true
        val resume = resumePoints.getString(RESUME, null)?.let(::JSONObject) ?: return false
        load(
            resume.getJSONObject("book"),
            resume.getLong("positionMs"),
            autoplay = false,
            pausedAt = if (resume.has("pausedAt")) resume.getLong("pausedAt") else null,
            ended = resume.getBoolean("ended"),
        )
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
        private const val MIN_BUFFER_MS = 120_000
        private const val MAX_BUFFER_MS = 240_000
        private const val STREAM_CACHE_BYTES = 256L * 1024 * 1024

        fun rewindAfterPauseMs(pausedForMs: Long): Long =
            when {
                pausedForMs >= 24 * HOUR_MS -> 30_000
                pausedForMs >= HOUR_MS -> 15_000
                pausedForMs >= 5 * MINUTE_MS -> 10_000
                else -> 0
            }

        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 60 * MINUTE_MS

        private var instance: BookPlayer? = null

        fun get(context: Context) = instance ?: BookPlayer(context.applicationContext).also { instance = it }

        fun hasBook(context: Context) = resumePoints(context).contains(RESUME)

        // Called from the download's own thread.
        fun downloaded(bookId: String) {
            Handler(Looper.getMainLooper()).post { instance?.takeIf { it.book?.id == bookId }?.reopen() }
        }

        private fun resumePoints(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

        private fun wholeBook(context: Context) =
            AppStore.state(context, AppStore.APP_SETTINGS)?.optJSONObject("settings")?.optBoolean("wholeBookProgress") ?: false
    }
}
