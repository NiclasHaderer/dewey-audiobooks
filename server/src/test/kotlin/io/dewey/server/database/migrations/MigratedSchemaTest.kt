package io.dewey.server.database.migrations

import io.dewey.server.DeweyTest
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class MigratedSchemaTest : DeweyTest(migrate = false) {
    @Test
    fun `migrations produce the schema the tables describe`() {
        DatabaseMigrator().migrateDatabase()
    }

    @Test
    fun `a database that drifted from the tables is refused`() {
        DatabaseMigrator().migrateDatabase()
        transaction(database) { exec("DROP INDEX access_token_user_id") }

        val error = assertFailsWith<IllegalStateException> { DatabaseMigrator().migrateDatabase() }

        assertContains(error.message.orEmpty(), "access_token_user_id")
    }
}
