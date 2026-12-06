package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("library")
data class JobSubjectLibrary(
    val libraryId: Uuid,
) : JobSubject
