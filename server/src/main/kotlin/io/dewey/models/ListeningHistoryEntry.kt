package io.dewey.models

import io.dewey.openapi.ktor.Description
import kotlinx.serialization.Serializable

@Serializable
data class ListeningHistoryEntry(
    @Description("Null once the book or its files are deleted")
    val book: Book?,
    val session: ListeningSession,
)
