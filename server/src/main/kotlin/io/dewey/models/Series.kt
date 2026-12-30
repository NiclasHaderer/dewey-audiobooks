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
    val cover: Image?,
    val description: String?,
    val genres: List<String>,
    // Only of the first few books, which are the ones a client draws
    val bookCovers: List<Image>,
    val addedAt: Instant,
)
