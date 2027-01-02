package io.dewey.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonElement

// The book as the page hands it to the player. Its tracks play as one, so a position counts from the start of the book.
@Serializable
class PlayingBook(
    val libraryId: String,
    val id: String,
    val title: String,
    val artist: String,
    val artwork: String? = null,
    val skipBackMs: Long,
    val skipForwardMs: Long,
    val restartMs: Long,
    val tracks: List<Track>,
    val chapters: List<Chapter>,
    // The page's own copy, which the player only keeps for the next page to show.
    val pageBook: JsonElement,
) {
    @Serializable
    class Track(
        val uri: String,
        val durationMs: Long,
    )

    @Serializable
    class Chapter(
        val startMs: Long,
        val endMs: Long,
        val title: String,
    )

    @Transient
    val durationMs = tracks.sumOf { it.durationMs }

    val ref get() = PlayStates.Ref(libraryId, id)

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

    fun nextChapterMs(positionMs: Long): Long? = chapters.getOrNull(chapterAt(positionMs) + 1)?.startMs

    // The start of the chapter, or of the one before when this one has barely started.
    fun previousChapterMs(positionMs: Long): Long? {
        val index = chapterAt(positionMs)
        val startMs = chapters.getOrNull(index)?.startMs ?: return null
        return if (positionMs - startMs > restartMs) startMs else chapters.getOrNull(index - 1)?.startMs
    }
}
