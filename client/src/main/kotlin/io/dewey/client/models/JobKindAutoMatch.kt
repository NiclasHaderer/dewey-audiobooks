package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("auto-match")
data class JobKindAutoMatch(
    val libraryId: Uuid? = null,
    val rematch: Boolean,
) : JobKind
