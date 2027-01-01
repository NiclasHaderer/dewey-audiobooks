package io.dewey.models

import io.dewey.openapi.ktor.Description
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class ListeningSession(
    @Description("Made up by the player, which sends the session again under the same id as it goes on")
    val id: Uuid,
    val startedAt: Instant,
    val endedAt: Instant,
    val startPositionMs: Long,
    val endPositionMs: Long,
    @Description("How long the book really played, without the pauses")
    val listenedMs: Long,
)
