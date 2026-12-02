package io.dewey.server.database

import io.dewey.server.database.migrations.SchemaTrackerTable
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.vendors.currentDialectMetadata
import java.nio.file.Path

private val SCHEMA_TABLES: Array<Table> by lazy { DEWEY_TABLES + SchemaTrackerTable }

/**
 * Fails when [database] differs from what the tables of this build would create. Migrations keep a database in step
 * with the tables, so a difference means it was damaged or changed outside Dewey, and every write past this point
 * could make it worse. Tables Dewey does not define are left alone, since backup tools such as Litestream add their own.
 */
fun verifySchema(
    database: Database,
    databaseFile: Path,
) {
    val actual = transaction(database) { schemaSnapshot() }
    val expected = referenceSchema()
    val differences =
        SCHEMA_TABLES.filter { expected[it] != actual[it] }.map { "Expected:\n${expected[it]}Found:\n${actual[it]}" }
    check(differences.isEmpty()) {
        "The database $databaseFile does not have the layout this version of Dewey expects, so it was damaged or " +
            "changed outside Dewey. Dewey stops so it does not write to it. Restore the file from a backup, or " +
            "report this at https://github.com/NiclasHaderer/dewey-audiobooks/issues with the differences below.\n" +
            differences.joinToString("\n")
    }
}

private fun referenceSchema(): Map<Table, String> {
    val reference = Database.connect("jdbc:sqlite::memory:", driver = "org.sqlite.JDBC")
    try {
        // An in-memory database lives as long as its connection, which is one transaction
        return transaction(reference) {
            SchemaUtils.create(*SCHEMA_TABLES)
            schemaSnapshot()
        }
    } finally {
        TransactionManager.closeAndUnregister(reference)
    }
}

private fun schemaSnapshot(): Map<Table, String> {
    currentDialectMetadata.resetCaches()
    val existing = currentDialectMetadata.allTablesNames().map { it.substringAfterLast('.').lowercase() }.toSet()
    val present = SCHEMA_TABLES.filter { it.tableName.lowercase() in existing }.toTypedArray()

    val columns = present.metadata { currentDialectMetadata.tableColumns(*it) }
    val indices = present.metadata { currentDialectMetadata.existingIndices(*it) }
    val primaryKeys = present.metadata { currentDialectMetadata.existingPrimaryKeys(*it) }
    val foreignKeys =
        present.metadata { tables ->
            currentDialectMetadata
                .columnConstraints(*tables)
                .entries
                .groupBy({ it.key.first }, { it.value })
                .mapValues { (_, constraints) ->
                    constraints.flatten().map {
                        "${it.from} -> ${it.target} onDelete=${it.deleteRule} onUpdate=${it.updateRule}"
                    }
                }
        }

    return SCHEMA_TABLES.associateWith { table ->
        buildString {
            appendLine("${table.tableName} present=${table in present}")
            columns[table].orEmpty().sortedBy { it.name }.forEach { appendLine("  column $it") }
            indices[table]
                .orEmpty()
                .map { "  index $it" }
                .sorted()
                .forEach { appendLine(it) }
            foreignKeys[table].orEmpty().sorted().forEach { appendLine("  foreignKey $it") }
            appendLine("  primaryKey ${primaryKeys[table]}")
        }
    }
}

private fun <T> Array<Table>.metadata(read: (Array<Table>) -> Map<Table, T>): Map<Table, T> =
    if (isEmpty()) emptyMap() else read(this)
