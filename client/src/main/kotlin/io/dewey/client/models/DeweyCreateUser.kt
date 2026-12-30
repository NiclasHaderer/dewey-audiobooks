package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyCreateUser<PERMISSIONS>(
    val currentPassword: String,
    val password: String,
    val permissions: PERMISSIONS,
    val username: String,
)
