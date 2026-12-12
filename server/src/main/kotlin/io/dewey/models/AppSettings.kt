package io.dewey.models

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val wholeBookProgress: Boolean = false,
)
