package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val wholeBookProgress: Boolean,
)
