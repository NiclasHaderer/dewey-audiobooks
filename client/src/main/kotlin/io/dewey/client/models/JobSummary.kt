package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class JobSummary(
    val createdAt: Instant,
    val errors: List<TaskError>,
    val finishedAt: Instant? = null,
    val kind: JobKind,
    val parentId: Long? = null,
    val progress: JobProgress,
    val startedAt: Instant? = null,
)
