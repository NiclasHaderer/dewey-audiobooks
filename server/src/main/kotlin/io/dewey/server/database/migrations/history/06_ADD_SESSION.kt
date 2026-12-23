package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

class `06_ADD_SESSION` : Migration() {
    private object User : UuidTable("user")

    private object Session : UuidTable("session") {
        val user = reference("user_id", User, onDelete = CASCADE).index()
        val userAgent = text("user_agent").nullable()
        val createdAt = long("created_at")
        val lastUsedAt = long("last_used_at").index()
    }

    override fun migrate() {
        SchemaUtils.create(Session)
    }
}
