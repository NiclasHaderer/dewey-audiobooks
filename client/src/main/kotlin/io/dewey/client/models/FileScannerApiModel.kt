package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class FileScannerApiModel(
    val label: String,
    val name: String,
)
