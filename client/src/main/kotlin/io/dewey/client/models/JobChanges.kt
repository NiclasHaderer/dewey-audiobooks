package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class JobChanges(
    val changed: List<JobSummary>,
    val removed: List<Long>,
)
