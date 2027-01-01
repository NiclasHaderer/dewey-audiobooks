package io.dewey.auth.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyRegistration(
    val open: Boolean,
    val firstUser: Boolean,
)
