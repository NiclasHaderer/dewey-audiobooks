package io.dewey.server.database

import io.dewey.server.DeweyTest
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class SchemaCheckTest : DeweyTest() {
    @Test
    fun `a database missing an index is refused`() {
        transaction(database) { exec("DROP INDEX access_token_user_id") }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), config.sqliteFile.toString())
        assertContains(error.message.orEmpty(), "CREATE INDEX access_token_user_id ON access_token (user_id)")
    }

    @Test
    fun `a database missing a column is refused`() {
        transaction(database) { exec("ALTER TABLE access_token DROP COLUMN last_used_at") }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), "ALTER TABLE access_token ADD last_used_at")
    }

    @Test
    fun `tables that other tools add to the database are left alone`() {
        transaction(database) { exec("CREATE TABLE _litestream_seq (id INTEGER PRIMARY KEY, seq INTEGER)") }

        verifySchema(database, config.sqliteFile)
    }
}
