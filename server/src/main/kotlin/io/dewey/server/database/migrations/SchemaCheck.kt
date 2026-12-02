package io.dewey.server.database.migrations

import io.dewey.server.database.DEWEY_TABLES
import io.dewey.server.database.sqliteUrl
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.vendors.currentDialectMetadata
import kotlin.io.path.createTempDirectory

/**
 * Fails when the default database differs from what [DEWEY_TABLES] would create, so a table change that ships without
 * its migration stops the server at startup instead of failing queries later.
 */
fun verifySchema() {
    // Taken first, since connecting the reference database makes it the default until it is unregistered
    val actual = transaction { schemaSnapshot() }
    val expected = referenceSchema()
    val differences =
        expected
            .zip(actual)
            .filter { (expected, actual) ->
                expected != actual
            }.joinToString("\n") { (expected, actual) ->
                "Expected:\n${expected}Found:\n$actual"
            }
    check(differences.isEmpty()) {
        "The database schema does not match the tables of this Dewey build. A table changed without a migration in " +
            "${DatabaseMigrator::class.java.packageName}.history that brings existing databases along.\n$differences"
    }
}

private fun referenceSchema(): List<String> {
    val dir = createTempDirectory("dewey-reference-schema")
    val reference = Database.connect(sqliteUrl(dir.resolve("reference.db")), driver = "org.sqlite.JDBC")
    try {
        transaction(reference) { SchemaUtils.create(*DEWEY_TABLES) }
        return transaction(reference) { schemaSnapshot() }
    } finally {
        TransactionManager.closeAndUnregister(reference)
        dir.toFile().deleteRecursively()
    }
}

/** One entry per table in [DEWEY_TABLES], in the same order, so two snapshots compare table by table. */
private fun schemaSnapshot(): List<String> {
    currentDialectMetadata.resetCaches()
    val existing = currentDialectMetadata.allTablesNames().map { it.substringAfterLast('.').lowercase() }.toSet()
    val present = DEWEY_TABLES.filter { it.tableName.lowercase() in existing }.toTypedArray()

    val columns = present.metadata { currentDialectMetadata.tableColumns(*it) }
    val indices = present.metadata { currentDialectMetadata.existingIndices(*it) }
    val primaryKeys = present.metadata { currentDialectMetadata.existingPrimaryKeys(*it) }

    return DEWEY_TABLES.sortedBy { it.tableName }.map { table ->
        buildString {
            appendLine("${table.tableName} present=${table in present}")
            columns[table].orEmpty().sortedBy { it.name }.forEach { appendLine("  column $it") }
            indices[table]
                .orEmpty()
                .map { "  index $it" }
                .sorted()
                .forEach { appendLine(it) }
            appendLine("  primaryKey ${primaryKeys[table]}")
        }
    }
}

private fun <T> Array<Table>.metadata(read: (Array<Table>) -> Map<Table, T>): Map<Table, T> =
    if (isEmpty()) emptyMap() else read(this)
