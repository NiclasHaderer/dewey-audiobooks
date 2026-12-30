package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class ListeningSession(
    val endPositionMs: Long,
    val endedAt: Instant,
    val id: Uuid,
    val listenedMs: Long,
    val startPositionMs: Long,
    val startedAt: Instant,
)
