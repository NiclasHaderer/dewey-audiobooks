package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class AutoSleepSettings(
    val enabled: Boolean,
    val from: String,
    val minutes: Int,
    val to: String,
)
