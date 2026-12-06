package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("file")
data class JobSubjectFile(
    val libraryId: Uuid? = null,
    val path: String,
) : JobSubject
