package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class ProgressUpdate(
    val at: Instant,
    val positionMs: Long,
    val sessions: List<ListeningSession>,
)
