package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class SetRating(
    val rating: Float? = null,
)
