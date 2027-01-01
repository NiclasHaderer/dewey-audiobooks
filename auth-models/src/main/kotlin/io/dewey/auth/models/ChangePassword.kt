package io.dewey.auth.models

import kotlinx.serialization.Serializable

@Serializable
open class DeweyChangePassword(
    open val ownPassword: String,
    open val newPassword: String,
    open val logoutOtherDevices: Boolean,
    open val revokeAccessTokens: Boolean,
)
