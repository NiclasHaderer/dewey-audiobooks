package io.dewey.server.database

import io.dewey.models.AppSettings
import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.DatabaseMigrator
import io.dewey.server.database.migrations.SchemaTrackerTable
import io.dewey.server.database.tables.UserSettingsTable
import io.dewey.server.newUser
import io.dewey.server.repositories.SettingsRepositoryImpl
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals

class MigrationTest : DeweyTest() {
    @Test
    fun `a database from before the user settings table gives every user their settings`() {
        val reader = newUser("reader")
        transaction(database) {
            SchemaUtils.drop(UserSettingsTable)
            SchemaTrackerTable.deleteWhere { version greater 1 }
        }

        DatabaseMigrator().migrateDatabase()

        verifySchema(database, config.sqliteFile)
        assertEquals(AppSettings(wholeBookProgress = false), SettingsRepositoryImpl().get(reader))
    }
}
