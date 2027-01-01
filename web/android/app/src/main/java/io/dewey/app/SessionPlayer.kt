package io.dewey.app

import android.net.Uri
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

// The notification shows the book as one item: the playing chapter, or with the whole book progress setting, the
// whole book, and every seek and skip from it goes through the book's own timeline.
class SessionPlayer(
    private val exo: ExoPlayer,
    private val player: BookPlayer,
    private val storage: AppStorage,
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
        if (currentSpan() != described) invalidateState()
    }

    private fun currentSpan(): Span? {
        val book = player.book ?: return null
        val index = book.chapterAt(player.currentPositionMs())
        val chapter = book.chapters.getOrNull(index)
        val wholeBook = storage.appSettings().wholeBookProgress
        if (wholeBook || chapter == null) return Span(index, 0, book.durationMs, chapter?.title)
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
        val span = currentSpan()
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
                .setMediaItem(
                    MediaItem
                        .Builder()
                        .setMediaId(book.id)
                        .setMediaMetadata(metadata)
                        .build(),
                ).setMediaMetadata(metadata)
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
            .setContentPositionMs { (player.currentPositionMs() - span.startMs).coerceIn(0, span.durationMs) }
            .setContentBufferedPositionMs {
                (book.trackStartMs(exo.currentMediaItemIndex) + exo.bufferedPosition - span.startMs)
                    .coerceIn(0, span.durationMs)
            }.build()
    }

    private fun neighbour(
        book: BookPlayer.Book,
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
            else -> player.seek((currentSpan()?.startMs ?: 0) + positionMs)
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
