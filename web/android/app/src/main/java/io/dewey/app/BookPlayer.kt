package io.dewey.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Plays a book without needing the page, which Android may freeze or end at any time. ExoPlayer only takes calls on the
// thread it was built on, so everything here runs on the main thread.
class BookPlayer private constructor(
    context: Context,
) {
    private val scope = MainScope()

    private val audio = BookAudio(context)

    // Whether the loaded book was ready to play at least once. StreamRetries reads this on ExoPlayer's playback thread.
    @Volatile
    private var wasReady = false

    private val exo = audio.createPlayer { wasReady }

    val dataSources get() = audio.dataSources

    val sessionPlayer = SessionPlayer(exo, this, AppStorage(context))

    private val sleepTimer =
        SleepTimer(
            context,
            scope,
            isPlaying = { exo.isPlaying },
            onChange = { emit() },
            onAsleep = { exo.playWhenReady = false },
        )

    private val progress =
        ProgressSaver(context, scope) { onChange?.invoke(PlaybackChange(snapshot(), PlaybackEvent.PROGRESS, it)) }

    private var pause = Pause()

    private var whilePlaying: Job? = null

    var onChange: ((PlaybackChange) -> Unit)? = null

    var book: PlayingBook? = null
        private set

    init {
        exo.addListener(Events())
    }

    private inner class Events : Player.Listener {
        private var wasPlaying = false

        // Media3 also calls this when only the reason changes, such as a pause after unplugged headphones already
        // paused the book.
        override fun onPlayWhenReadyChanged(
            playWhenReady: Boolean,
            reason: Int,
        ) {
            if (playWhenReady == wasPlaying) return
            wasPlaying = playWhenReady
            if (playWhenReady) onPlay() else onPause()
        }

        private fun onPlay() {
            pause.playPressed()
            sleepTimer.played()
            pause.resumeAt(currentPositionMs(), System.currentTimeMillis())?.let(::seek)
            emit(PlaybackEvent.PLAY)
        }

        private fun onPause() {
            pause.paused(System.currentTimeMillis())
            save()
            emit(PlaybackEvent.PAUSE)
        }

        // The end of the last file is the end of the book, which counts as paused, as it does for an <audio> element, so
        // play starts it again.
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) wasReady = true
            if (state != Player.STATE_ENDED) return emit()
            pause.ended()
            exo.playWhenReady = false
            emit(PlaybackEvent.ENDED)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return emit()
            pause.seeked()
            sleepTimer.restart()
            save()
            emit(PlaybackEvent.SEEKED)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            whilePlaying?.cancel()
            // The rewind on play can already have stopped the player to load again when this arrives.
            if (exo.isPlaying) pause.heard() else progress.stoppedListening()
            if (isPlaying) whilePlaying = scope.launch { followPlayback() }
            sleepTimer.listenForActivity()
            emit()
        }

        override fun onPlaybackParametersChanged(parameters: PlaybackParameters) = emit()

        override fun onVolumeChanged(volume: Float) = emit()

        // Media3 leaves a failed player set to play, so it would start by itself once it is prepared again.
        override fun onPlayerError(error: PlaybackException) {
            exo.playWhenReady = false
        }
    }

    private suspend fun followPlayback() {
        while (true) {
            repeat(FOLLOWS_PER_SAVE) {
                delay(FOLLOW_MS)
                followPosition()
            }
            save()
            sleepTimer.check()
        }
    }

    private fun followPosition() {
        val playing = book ?: return
        val positionMs = currentPositionMs()
        sleepTimer.follow(playing, positionMs)
        if (exo.isPlaying) progress.listened(playing, positionMs)
        emit()
    }

    fun currentPositionMs(): Long = book?.let { it.trackStartMs(exo.currentMediaItemIndex) + exo.currentPosition } ?: 0

    fun snapshot() =
        PlaybackSnapshot(
            positionMs = currentPositionMs(),
            paused = !exo.playWhenReady,
            loading = exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING,
            volume = exo.volume,
            speed = exo.playbackParameters.speed,
            sleep = sleepTimer.sleep,
        )

    private fun emit(event: PlaybackEvent? = null) {
        onChange?.invoke(PlaybackChange(snapshot(), event))
        sessionPlayer.refresh()
    }

    private fun resumePoint(): ResumePoint? {
        // While playing, now is when the book was last heard, which is what a process that dies mid-play rewinds from.
        val heardAt = if (exo.playWhenReady) System.currentTimeMillis() else pause.lastHeardAt
        return book?.let { ResumePoint(currentPositionMs(), heardAt, pause.ended, it) }
    }

    private fun save() {
        resumePoint()?.let(progress::save)
    }

    fun load(
        next: PlayingBook,
        positionMs: Long,
        autoplay: Boolean,
        pause: Pause = Pause(),
    ) {
        if (book?.id != next.id) {
            save()
            sleepTimer.bookChanged()
        }
        book = next
        this.pause = pause
        val (index, offsetMs) = next.locateTrack(positionMs)
        exo.setMediaItems(next.tracks.map { MediaItem.fromUri(it.uri) }, index, offsetMs)
        // Reset after the old book is replaced, so its retries do not end early and fail the new one.
        wasReady = false
        exo.playWhenReady = autoplay
        exo.prepare()
        sessionPlayer.describe()
        // A freshly started book has no stored progress yet, so it is missing from continue listening until the server
        // has seen it once. A book only brought back, paused, leaves the server's copy alone, which may have been marked
        // finished since.
        if (autoplay) save() else resumePoint()?.let(progress::saveOnPhone)
    }

    fun resumeStored(): Boolean {
        if (book != null) return true
        val stored = progress.savedOnPhone() ?: return false
        load(stored.book, stored.positionMs, autoplay = false, Pause(stored.pausedAt, stored.ended))
        return true
    }

    // Without sync the stored position stays untouched. The server derives the finished flag from the position, so a
    // write here would undo a mark as finished for the same book.
    fun unload(sync: Boolean) {
        if (sync) save()
        book = null
        // Stopping alone leaves the player set to play, and starting the next book would then not count as pressing play.
        exo.playWhenReady = false
        sleepTimer.set(SleepState.OFF)
        exo.stop()
        exo.clearMediaItems()
        progress.clearPhone()
        sessionPlayer.describe()
        emit(PlaybackEvent.STOPPED)
    }

    // Opens the current track anew. One that already streams would otherwise do so to its end, which can be hours.
    private fun reopen() {
        val items = List(exo.mediaItemCount, exo::getMediaItemAt)
        exo.setMediaItems(items, exo.currentMediaItemIndex, exo.currentPosition)
        exo.prepare()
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

    fun skip(byMs: Long) = seek(currentPositionMs() + byMs)

    fun nextChapter() {
        book?.nextChapterMs(currentPositionMs())?.let(::seek)
    }

    fun previousChapter() {
        book?.previousChapterMs(currentPositionMs())?.let(::seek)
    }

    fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)

    fun setVolume(volume: Float) {
        exo.volume = volume
    }

    fun setSleep(next: SleepState) = sleepTimer.set(next)

    companion object {
        private const val FOLLOW_MS = 250L
        private const val FOLLOWS_PER_SAVE = 60

        private var instance: BookPlayer? = null

        fun get(context: Context) = instance ?: BookPlayer(context.applicationContext).also { instance = it }

        // Called from the download's own thread.
        fun downloaded(bookId: String) {
            Handler(Looper.getMainLooper()).post { instance?.takeIf { it.book?.id == bookId }?.reopen() }
        }
    }
}
