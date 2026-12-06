package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("item")
data class TaskSubjectItem(
    val entity: MatchableEntity,
    val id: Uuid,
    val libraryId: Uuid,
) : TaskSubject
