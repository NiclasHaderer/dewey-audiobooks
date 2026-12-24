package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class Series(
    val addedAt: Instant,
    val authors: List<NamedId>,
    val bookCoverIDs: List<Uuid>,
    val bookCoverPreviews: List<ImagePreview?>,
    val coverID: Uuid? = null,
    val coverPreview: ImagePreview? = null,
    val description: String? = null,
    val genres: List<String>,
    val id: Uuid,
    val libraryId: Uuid,
    val primaryWorks: Int? = null,
    val provider: String? = null,
    val providerID: String? = null,
    val title: String,
    val totalBooks: Int? = null,
)
