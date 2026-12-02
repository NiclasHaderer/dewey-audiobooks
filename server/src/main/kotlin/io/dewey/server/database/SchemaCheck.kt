package io.dewey.server.database

import io.dewey.server.database.migrations.SchemaTrackerTable
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import java.nio.file.Path

// Tables Dewey does not define are not a difference, since backup tools such as Litestream add their own
fun verifySchema(
    database: Database,
    databaseFile: Path,
) {
    val repairs =
        transaction(database) {
            MigrationUtils.statementsRequiredForDatabaseMigration(*DEWEY_TABLES, SchemaTrackerTable, withLogs = false)
        }
    check(repairs.isEmpty()) {
        "The database $databaseFile does not have the right shape:\n" + repairs.joinToString("\n")
    }
}
