package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `12_ADD_AUTO_SLEEP` : Migration() {
    private object UserSettings : Table("user_settings") {
        val autoSleep =
            text("auto_sleep").default("""{"enabled":false,"from":"22:00","to":"06:00","minutes":30}""")
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(UserSettings).forEach { transaction.exec(it) }
    }
}
