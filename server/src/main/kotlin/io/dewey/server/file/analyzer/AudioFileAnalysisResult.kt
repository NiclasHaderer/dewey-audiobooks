package io.dewey.server.file.analyzer

import kotlin.time.Instant

class AudioFileAnalysisResult(
    val metadata: FileMetadata,
    val durationMs: Long,
    val path: String,
    val lastModified: Instant,
    val sizeBytes: Long,
)
