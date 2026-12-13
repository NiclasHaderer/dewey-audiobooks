package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class BookSeries(
    val id: Uuid,
    val index: Float? = null,
    val title: String,
)
