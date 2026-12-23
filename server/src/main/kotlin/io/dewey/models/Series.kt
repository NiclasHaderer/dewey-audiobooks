package io.dewey.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
open class Series(
    val id: Uuid,
    val libraryId: Uuid,
    val authors: List<NamedId>,
    val title: String,
    val provider: String?,
    val providerID: String?,
    val totalBooks: Int?,
    val primaryWorks: Int?,
    val coverID: Uuid?,
    val coverPreview: ImagePreview?,
    val description: String?,
    val genres: List<String>,
    val bookCoverIDs: List<Uuid>,
    // Only of the first few bookCoverIDs, which are the ones a client draws
    val bookCoverPreviews: List<ImagePreview?>,
    val addedAt: Instant,
)
