package io.dewey.app

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the player tells the page.
@Serializable
class PlaybackChange(
    val snapshot: PlaybackSnapshot,
    val event: PlaybackEvent? = null,
    val progress: PlayStates.Outcome? = null,
)

@Serializable
class PlaybackSnapshot(
    val positionMs: Long,
    val paused: Boolean,
    val loading: Boolean,
    val volume: Float,
    val speed: Float,
    val sleep: SleepState,
)

@Serializable
enum class PlaybackEvent {
    @SerialName("play")
    PLAY,

    @SerialName("pause")
    PAUSE,

    @SerialName("seeked")
    SEEKED,

    @SerialName("ended")
    ENDED,

    @SerialName("stopped")
    STOPPED,

    @SerialName("progress")
    PROGRESS,
}
