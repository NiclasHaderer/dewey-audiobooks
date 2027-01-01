package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class ServerSettings(
    val allowNewSignups: Boolean,
)
