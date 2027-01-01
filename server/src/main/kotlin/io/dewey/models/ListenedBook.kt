package io.dewey.models

import kotlinx.serialization.Serializable

@Serializable
data class ListenedBook(
    val book: Book,
    val listenedMs: Long,
)
