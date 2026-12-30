package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `13_ADD_DISC_NR` : Migration() {
    private object Track : UuidTable("track") {
        val discNr = integer("disc_nr").nullable()
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(Track).forEach { transaction.exec(it) }
    }
}
