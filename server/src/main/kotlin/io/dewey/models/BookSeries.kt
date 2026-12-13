package io.dewey.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class BookSeries(
    val id: Uuid,
    val title: String,
    val index: Float?,
)
