package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class StartJobs(
    val libraryIds: List<Uuid>? = null,
    val reanalyze: Boolean,
    val type: JobType,
)
