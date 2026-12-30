package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

object UserSettingsTable : Table("user_settings") {
    val user = reference("user_id", UserTable, onDelete = ReferenceOption.CASCADE)
    val wholeBookProgress = bool("whole_book_progress").default(false)
    val continueListeningWeeks = integer("continue_listening_weeks").default(8)

    override val primaryKey = PrimaryKey(user)
}
