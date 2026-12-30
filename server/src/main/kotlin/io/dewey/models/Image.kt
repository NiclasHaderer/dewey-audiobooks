package io.dewey.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class Image(
    val id: Uuid,
    // Missing, like the blur, when the server cannot decode the image.
    val width: Int?,
    val height: Int?,
    // A tiny version as a data url, to draw in place of the image until that has loaded.
    val blur: String?,
)
