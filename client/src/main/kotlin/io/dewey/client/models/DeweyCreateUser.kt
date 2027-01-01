package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyCreateUser<PERMISSIONS>(
    val ownPassword: String,
    val password: String,
    val permissions: PERMISSIONS,
    val username: String,
)
