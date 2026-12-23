package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class ImagePreview(
    val blur: String,
    val height: Int,
    val width: Int,
)
