package io.dewey.models

import io.dewey.openapi.ktor.Description
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class ListeningSession(
    @Description("Chosen by the player, which updates the session by sending it again with the same id")
    val id: Uuid,
    val startedAt: Instant,
    val endedAt: Instant,
    val startPositionMs: Long,
    val endPositionMs: Long,
    @Description("How long the book really played, without the pauses")
    val listenedMs: Long,
)
