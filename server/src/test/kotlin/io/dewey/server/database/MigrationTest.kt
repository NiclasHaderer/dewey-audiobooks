package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.DatabaseMigrator
import io.dewey.server.database.migrations.SchemaTrackerTable
import io.dewey.server.database.migrations.checkRowsSurvive
import io.dewey.server.database.migrations.generateMigration
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MigrationTest : DeweyTest() {
    @Test
    fun `a database from before the user settings table is brought up to date`() {
        transaction(database) {
            exec("DROP TABLE user_settings")
            SchemaTrackerTable.deleteWhere { version greater 1 }
        }

        DatabaseMigrator().migrateDatabase()

        verifySchema(database, config.sqliteFile)
    }
}

class GenerateMigrationTest {
    @Test
    fun `no migration is written while the migrations match the tables`() {
        val history = createTempDirectory("dewey-history")

        val error = assertFailsWith<IllegalStateException> { generateMigration("NOTHING", history) }

        assertContains(error.message.orEmpty(), "Change a table")
        assertEquals(emptyList(), history.listDirectoryEntries())
    }

    @Test
    fun `a NOT NULL column without a default is refused, since tables with rows cannot take it`() {
        val unfillable = "ALTER TABLE book ADD subtitle TEXT NOT NULL"

        val error = assertFailsWith<IllegalStateException> { checkRowsSurvive(listOf(unfillable)) }

        assertContains(error.message.orEmpty(), unfillable)
        checkRowsSurvive(
            listOf(
                "ALTER TABLE book ADD subtitle TEXT DEFAULT '' NOT NULL",
                "ALTER TABLE book ADD subtitle TEXT NULL",
                "CREATE TABLE IF NOT EXISTS t (id INT NOT NULL)",
            ),
        )
    }
}
