package io.dewey.client.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class LoginSession(
    val createdAt: Instant,
    val id: Uuid,
    val lastUsedAt: Instant,
    val userAgent: String? = null,
)
