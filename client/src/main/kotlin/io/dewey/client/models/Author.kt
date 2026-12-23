package io.dewey.client.models

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class Author(
    val addedAt: Instant,
    val biography: String? = null,
    val birthDate: LocalDate? = null,
    val bornIn: String? = null,
    val deathDate: LocalDate? = null,
    val id: Uuid,
    val imageID: Uuid? = null,
    val imagePreview: ImagePreview? = null,
    val libraryId: Uuid,
    val name: String,
    val provider: String? = null,
    val providerID: String? = null,
    val website: String? = null,
)
