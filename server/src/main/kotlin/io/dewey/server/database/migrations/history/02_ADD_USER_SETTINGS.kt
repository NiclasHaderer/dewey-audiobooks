package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select

class `02_ADD_USER_SETTINGS` : Migration() {
    private object User : UuidTable("user")

    private object UserSettings : Table("user_settings") {
        val user = reference("user_id", User, onDelete = CASCADE)
        val wholeBookProgress = bool("whole_book_progress").default(false)
        override val primaryKey = PrimaryKey(user)
    }

    override fun migrate() {
        SchemaUtils.create(UserSettings)
        UserSettings.insert(User.select(User.id), columns = listOf(UserSettings.user))
    }
}
