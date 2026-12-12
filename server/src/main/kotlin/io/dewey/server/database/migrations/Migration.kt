package io.dewey.server.database.migrations

import org.jetbrains.exposed.v1.jdbc.transactions.transaction

abstract class Migration {
    abstract fun migrate()
}

// The statements are frozen SQL, never derived from the table objects: those describe the latest schema, and a
// migration has to keep doing what it did when it was written. `just migration <NAME>` generates one.
abstract class SqlMigration(
    private vararg val sql: String,
) : Migration() {
    override fun migrate() = transaction { sql.forEach { exec(it) } }
}
