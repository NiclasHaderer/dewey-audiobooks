package io.dewey.models

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class BookFile(
    val trackId: Uuid,
    val path: String,
)
