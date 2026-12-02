package io.dewey.server.database

import io.dewey.server.database.migrations.SchemaTrackerTable
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.vendors.currentDialectMetadata
import java.nio.file.Path

private val SCHEMA_TABLES: List<Table> by lazy { DEWEY_TABLES.toList() + SchemaTrackerTable }

/**
 * Fails when [database] differs from what the tables of this build would create. Migrations keep a database in step
 * with the tables, so a difference means it was damaged or changed outside Dewey, and every write past this point
 * could make it worse.
 */
fun verifySchema(
    database: Database,
    databaseFile: Path,
) {
    val actual = transaction(database) { schemaSnapshot() }
    val expected = referenceSchema()
    val differences =
        (expected.keys + actual.keys).sorted().mapNotNull { table ->
            val wanted = expected[table] ?: absent(table)
            val found = actual[table] ?: absent(table)
            "Expected:\n${wanted}Found:\n$found".takeIf { wanted != found }
        }
    check(differences.isEmpty()) {
        "The database $databaseFile does not have the layout this version of Dewey expects, so it was damaged or " +
            "changed outside Dewey. Dewey stops so it does not write to it. Restore the file from a backup, or " +
            "report this at https://github.com/NiclasHaderer/dewey-audiobooks/issues with the differences below.\n" +
            differences.joinToString("\n")
    }
}

// Connecting makes the reference the default database until it is unregistered, so this runs at startup only,
// before anything opens a transaction without naming its database
private fun referenceSchema(): Map<String, String> {
    val reference = Database.connect("jdbc:sqlite::memory:", driver = "org.sqlite.JDBC")
    try {
        // An in-memory database lives as long as its connection, which is one transaction
        return transaction(reference) {
            SchemaUtils.create(*SCHEMA_TABLES.toTypedArray())
            schemaSnapshot()
        }
    } finally {
        TransactionManager.closeAndUnregister(reference)
    }
}

private fun absent(table: String) = "$table present=false\n"

/** Every table of this build and every table in the database, by name. */
private fun schemaSnapshot(): Map<String, String> {
    currentDialectMetadata.resetCaches()
    val existing = currentDialectMetadata.allTablesNames().map { it.substringAfterLast('.').lowercase() }.toSet()
    val present = SCHEMA_TABLES.filter { it.tableName.lowercase() in existing }.toTypedArray()

    val columns = present.metadata { currentDialectMetadata.tableColumns(*it) }
    val indices = present.metadata { currentDialectMetadata.existingIndices(*it) }
    val primaryKeys = present.metadata { currentDialectMetadata.existingPrimaryKeys(*it) }

    val known =
        present.associate { table ->
            table.tableName.lowercase() to
                buildString {
                    appendLine("${table.tableName.lowercase()} present=true")
                    columns[table].orEmpty().sortedBy { it.name }.forEach { appendLine("  column $it") }
                    indices[table]
                        .orEmpty()
                        .map { "  index $it" }
                        .sorted()
                        .forEach { appendLine(it) }
                    appendLine("  primaryKey ${primaryKeys[table]}")
                }
        }
    val unknown = (existing - known.keys).associateWith { "$it present=true\n" }
    return known + unknown
}

private fun <T> Array<Table>.metadata(read: (Array<Table>) -> Map<Table, T>): Map<Table, T> =
    if (isEmpty()) emptyMap() else read(this)
