package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class ListeningHistoryEntry(
    val book: Book,
    val session: ListeningSession,
)
