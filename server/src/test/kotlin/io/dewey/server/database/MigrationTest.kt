package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.DatabaseMigrator
import io.dewey.server.database.migrations.SchemaTrackerTable
import io.dewey.server.database.tables.UserSettingsTable
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test

class MigrationTest : DeweyTest() {
    @Test
    fun `a database from before the user settings table is brought up to date`() {
        transaction(database) {
            SchemaUtils.drop(UserSettingsTable)
            SchemaTrackerTable.deleteWhere { version greater 1 }
        }

        DatabaseMigrator().migrateDatabase()

        verifySchema(database, config.sqliteFile)
    }
}
