package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyChangePassword(
    val logoutOtherDevices: Boolean,
    val newPassword: String,
    val ownPassword: String,
    val revokeAccessTokens: Boolean,
)
