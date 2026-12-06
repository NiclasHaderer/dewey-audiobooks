package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("file-imports")
data class JobKindFileImports(
    val libraryId: Uuid? = null,
) : JobKind
