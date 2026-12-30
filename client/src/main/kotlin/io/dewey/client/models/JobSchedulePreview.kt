package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class JobSchedulePreview(
    val nextScanAt: Instant? = null,
)
