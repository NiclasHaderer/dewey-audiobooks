package io.dewey.server.api

import kotlinx.serialization.Serializable

@Serializable
data class FileScannerApiModel(
    val name: String,
    val label: String,
)
