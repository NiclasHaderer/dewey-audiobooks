package io.dewey.server.database.migrations

// Migrations declare their own copies of the tables they touch, because database/tables always describes the
// latest schema and an old migration built from it would no longer do what it did when it shipped.
abstract class Migration {
    abstract fun migrate()
}
