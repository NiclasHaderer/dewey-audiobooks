package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class BookFile(
    val path: String,
    val trackId: Uuid,
)
