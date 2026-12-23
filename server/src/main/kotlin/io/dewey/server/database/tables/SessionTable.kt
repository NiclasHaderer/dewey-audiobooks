package io.dewey.server.database.tables

import io.dewey.server.database.extensions.timestampMillis
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.UuidTable

object SessionTable : UuidTable("session") {
    val user = reference("user_id", UserTable, onDelete = ReferenceOption.CASCADE).index()
    val userAgent = text("user_agent").nullable()
    val createdAt = timestampMillis("created_at")
    val lastUsedAt = timestampMillis("last_used_at").index()
}
