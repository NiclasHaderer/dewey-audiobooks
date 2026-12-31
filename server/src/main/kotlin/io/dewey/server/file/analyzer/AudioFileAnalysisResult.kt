package io.dewey.server.file.analyzer

import io.dewey.server.database.tables.TrackChapter
import kotlin.time.Instant

class AudioFileAnalysisResult(
    val title: String,
    val book: String,
    val metadata: FileMetadata,
    val durationMs: Long,
    val path: String,
    val lastModified: Instant,
    val sizeBytes: Long,
    val chapters: List<TrackChapter> = emptyList(),
)
