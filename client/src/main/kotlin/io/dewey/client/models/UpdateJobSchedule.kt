package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class UpdateJobSchedule(
    val scanCron: String? = null,
)
