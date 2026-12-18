package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class SeriesLink(
    val id: Uuid,
    val index: Float? = null,
)
