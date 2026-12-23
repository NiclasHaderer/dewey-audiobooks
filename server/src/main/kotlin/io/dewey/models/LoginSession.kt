package io.dewey.models

import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A login of the web app or the Android app. */
@Serializable
data class LoginSession(
    val id: Uuid,
    val userAgent: String?,
    val createdAt: Instant,
    val lastUsedAt: Instant,
)
