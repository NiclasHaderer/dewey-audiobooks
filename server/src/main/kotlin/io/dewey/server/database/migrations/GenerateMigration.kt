package io.dewey.server.database.migrations

import io.dewey.server.database.DEWEY_TABLES
import io.dewey.server.database.sqliteDataSource
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

private const val HISTORY_DIR = "server/src/main/kotlin/io/dewey/server/database/migrations/history"

private val NAME = "[A-Z][A-Z0-9_]*".toRegex()

// Applies every migration to an empty database and writes the statements that take it to what the tables describe.
fun generateMigration(
    name: String,
    historyDir: Path,
): Path {
    require(NAME.matches(name)) { "Name the migration in SCREAMING_SNAKE_CASE, like ADD_USER_SETTINGS, not '$name'" }
    val scratch = createTempDirectory("dewey-migration")
    val dataSource = sqliteDataSource(scratch.resolve("dewey.sqlite"), importThreads = 0)
    val database = Database.connect(dataSource)
    try {
        val migrator = DatabaseMigrator()
        if (migrator.latestVersion > 0) migrator.migrateDatabase()
        val statements =
            transaction(database) {
                MigrationUtils.statementsRequiredForDatabaseMigration(*DEWEY_TABLES, withLogs = false)
            }
        check(statements.isNotEmpty()) {
            "The migrations already build what the tables describe. Change a table in database/tables first."
        }
        checkRowsSurvive(statements)
        val className = "%02d_%s".format(migrator.latestVersion + 1, name)
        val file = historyDir.resolve("$className.kt")
        file.writeText(source(className, statements))
        return file
    } finally {
        TransactionManager.closeAndUnregister(database)
        dataSource.close()
        scratch.toFile().deleteRecursively()
    }
}

private val ADD_COLUMN = "ALTER TABLE .* ADD ".toRegex(RegexOption.IGNORE_CASE)

// The scratch database has no rows, so it accepts a NOT NULL column without a default that SQLite rejects on every
// table that has rows, which would stop a real server from starting.
internal fun checkRowsSurvive(statements: List<String>) {
    val unfillable =
        statements.filter {
            ADD_COLUMN.containsMatchIn(it) && it.contains("NOT NULL", ignoreCase = true) &&
                !it.contains("DEFAULT", ignoreCase = true)
        }
    check(unfillable.isEmpty()) {
        "These columns cannot be added to tables that have rows, give them a default or make them nullable:\n" +
            unfillable.joinToString("\n")
    }
}

private fun source(
    className: String,
    statements: List<String>,
): String =
    buildString {
        appendLine("package io.dewey.server.database.migrations.history")
        appendLine()
        appendLine("import io.dewey.server.database.migrations.SqlMigration")
        appendLine()
        appendLine("class `$className` :")
        appendLine("    SqlMigration(")
        for (statement in statements) {
            appendLine("        \"\"\"${statement.replace("$", "\${'$'}")}\"\"\",")
        }
        appendLine("    )")
    }

fun main(args: Array<String>) {
    val name = args.singleOrNull() ?: error("Usage: just migration <NAME>")
    println("Wrote ${generateMigration(name, Path(HISTORY_DIR))}")
}
