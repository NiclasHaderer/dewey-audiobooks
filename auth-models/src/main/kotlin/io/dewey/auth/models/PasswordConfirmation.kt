package io.dewey.auth.models

import kotlinx.serialization.Serializable

@Serializable
data class PasswordConfirmation(
    val password: String,
)
