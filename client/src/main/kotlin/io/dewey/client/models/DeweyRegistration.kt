package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyRegistration(
    val firstUser: Boolean,
    val open: Boolean,
)
