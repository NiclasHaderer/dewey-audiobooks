package io.dewey.server.database

import io.dewey.server.DeweyTest
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class SchemaCheckTest : DeweyTest() {
    @Test
    fun `a freshly created database matches the tables`() {
        verifySchema(database, config.sqliteFile)
    }

    @Test
    fun `a database missing part of a table is refused`() {
        transaction(database) { exec("DROP INDEX access_token_user_id") }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), "access_token_user_id")
        assertContains(error.message.orEmpty(), config.sqliteFile.toString())
    }

    @Test
    fun `a database with a table this build does not know is refused`() {
        transaction(database) { exec("CREATE TABLE leftover (id INTEGER PRIMARY KEY)") }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), "leftover present=true")
    }
}
