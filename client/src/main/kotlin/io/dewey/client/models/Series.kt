package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class Series(
    val addedAt: Instant,
    val authors: List<NamedId>,
    val bookCovers: List<Image>,
    val cover: Image? = null,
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
