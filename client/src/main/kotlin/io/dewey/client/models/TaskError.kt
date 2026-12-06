package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class TaskError(
    val message: String,
    val subject: TaskSubject? = null,
)
