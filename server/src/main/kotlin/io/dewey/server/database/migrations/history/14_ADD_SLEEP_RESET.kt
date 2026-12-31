package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `14_ADD_SLEEP_RESET` : Migration() {
    private object UserSettings : Table("user_settings") {
        val resetSleepOnActivity = bool("reset_sleep_on_activity").default(false)
        val motionSensitivity = varchar("motion_sensitivity", 16).default("MEDIUM")
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(UserSettings).forEach { transaction.exec(it) }
    }
}
