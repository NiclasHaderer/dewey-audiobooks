package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("scan")
data class StartJobsScan(
    val libraryIds: List<Uuid>? = null,
    val reanalyze: Boolean,
) : StartJobs
