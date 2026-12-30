package io.dewey.auth.models

import kotlinx.serialization.Serializable

@Serializable
open class DeweyCreateUser<PERMISSIONS>(
    open val username: String,
    open val password: String,
    open val permissions: PERMISSIONS,
    open val currentPassword: String,
)
