package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyCreateUser<PERMISSIONS>(
    val password: String,
    val permissions: PERMISSIONS,
    val username: String,
)
