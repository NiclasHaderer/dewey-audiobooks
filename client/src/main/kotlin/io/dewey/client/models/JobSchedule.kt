package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class JobSchedule(
    val nextScanAt: Instant? = null,
    val scanCron: String? = null,
    val timeZone: String,
)
