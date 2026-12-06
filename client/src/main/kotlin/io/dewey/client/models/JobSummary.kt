package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class JobSummary(
    val createdAt: Instant,
    val errors: List<TaskError>,
    val finishedAt: Instant? = null,
    val parentId: Long? = null,
    val progress: JobProgress,
    val queue: String,
    val startedAt: Instant? = null,
    val subject: JobSubject? = null,
    val type: JobType,
)
