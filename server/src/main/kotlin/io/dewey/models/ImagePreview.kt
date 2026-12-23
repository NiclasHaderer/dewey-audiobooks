package io.dewey.models

import kotlinx.serialization.Serializable

/** What a client needs to draw an image's place before the image itself has loaded. */
@Serializable
data class ImagePreview(
    val width: Int,
    val height: Int,
    val blur: String,
)
