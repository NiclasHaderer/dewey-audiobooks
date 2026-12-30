package io.dewey.server.api

import io.dewey.models.ListeningSession
import io.dewey.openapi.ktor.Description
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class ProgressUpdate(
    val positionMs: Long,
    @Description("When the book was at this position, now if left out. An older position never replaces a newer one.")
    val at: Instant? = null,
    @Description("What was listened to since the last update, including sessions that are still going on")
    val sessions: List<ListeningSession> = emptyList(),
)

@Serializable
data class SetFinished(
    val finished: Boolean,
)

@Serializable
data class SetDismissed(
    val dismissed: Boolean,
)

@Serializable
data class SetRating(
    val rating: Float?,
)
