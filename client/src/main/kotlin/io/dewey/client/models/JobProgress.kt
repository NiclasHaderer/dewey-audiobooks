package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class JobProgress(
    val failed: Int,
    val jobId: Long,
    val status: JobStatus,
    val succeeded: Int,
    val total: Int,
)
