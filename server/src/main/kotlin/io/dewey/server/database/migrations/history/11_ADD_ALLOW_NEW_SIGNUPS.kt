package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `11_ADD_ALLOW_NEW_SIGNUPS` : Migration() {
    private object ServerSettings : Table("server_settings") {
        val allowNewSignups = bool("allow_new_signups").default(false)
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(ServerSettings).forEach { transaction.exec(it) }
    }
}
