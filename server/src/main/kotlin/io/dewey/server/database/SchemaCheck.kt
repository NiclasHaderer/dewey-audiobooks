package io.dewey.server.database

import io.dewey.server.database.migrations.SchemaTrackerTable
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import java.nio.file.Path

/**
 * Fails when [database] is missing tables, columns or indices of this build, or has columns or indices it does not
 * define. Migrations keep a database in step with the tables, so a difference means it was damaged or changed outside
 * Dewey, and every write past this point could make it worse. Tables Dewey does not define are left alone, since
 * backup tools such as Litestream add their own.
 */
fun verifySchema(
    database: Database,
    databaseFile: Path,
) {
    val repairs =
        transaction(database) {
            MigrationUtils.statementsRequiredForDatabaseMigration(*DEWEY_TABLES, SchemaTrackerTable, withLogs = false)
        }
    check(repairs.isEmpty()) {
        "The database $databaseFile does not have the layout this version of Dewey expects, so it was damaged or " +
            "changed outside Dewey. Dewey stops so it does not write to it. Restore the file from a backup, or " +
            "report this at https://github.com/NiclasHaderer/dewey-audiobooks/issues with the statements below, " +
            "which would bring it back to the expected layout.\n" + repairs.joinToString("\n")
    }
}
