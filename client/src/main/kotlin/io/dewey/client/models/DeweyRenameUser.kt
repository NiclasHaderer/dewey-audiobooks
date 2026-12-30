package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyRenameUser(
    val currentPassword: String,
    val username: String,
)
