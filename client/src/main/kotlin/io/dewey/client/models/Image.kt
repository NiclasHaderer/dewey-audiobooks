package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class Image(
    val blur: String? = null,
    val height: Int? = null,
    val id: Uuid,
    val width: Int? = null,
)
