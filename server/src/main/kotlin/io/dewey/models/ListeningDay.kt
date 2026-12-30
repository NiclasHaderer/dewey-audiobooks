package io.dewey.models

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class ListeningDay(
    val date: LocalDate,
    val listenedMs: Long,
)
