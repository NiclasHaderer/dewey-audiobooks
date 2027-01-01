package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class DeweyModifyPermissions<PERMISSIONS>(
    val ownPassword: String,
    val permissions: PERMISSIONS,
)
