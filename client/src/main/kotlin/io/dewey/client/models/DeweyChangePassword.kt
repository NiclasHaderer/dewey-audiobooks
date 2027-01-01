package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyChangePassword(
    val newPassword: String,
    val ownPassword: String,
)
