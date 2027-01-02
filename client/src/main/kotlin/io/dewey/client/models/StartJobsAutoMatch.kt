package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("auto-match")
data class StartJobsAutoMatch(
    val libraryIds: List<Uuid>? = null,
    val rematch: Boolean,
) : StartJobs
