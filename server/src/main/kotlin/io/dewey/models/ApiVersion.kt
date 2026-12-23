package io.dewey.models

import kotlinx.serialization.Serializable

@Serializable
data class ApiVersion(
    val version: String,
    val release: String,
)
