package io.dewey.server.api

import io.dewey.server.file.analyzer.AudioFileAnalyzer
import kotlinx.serialization.Serializable

@Serializable
data class FileScannerApiModel(
    val name: String,
    val label: String,
)

fun AudioFileAnalyzer.toApiModel() = FileScannerApiModel(name, label)
