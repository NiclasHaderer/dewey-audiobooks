package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `10_ADD_CONTINUE_LISTENING_WEEKS` : Migration() {
    private object UserSettings : Table("user_settings") {
        val continueListeningWeeks = integer("continue_listening_weeks").default(8)
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(UserSettings).forEach { transaction.exec(it) }
    }
}
