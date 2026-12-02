package io.dewey.server.database

import io.dewey.server.DeweyTest
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class SchemaCheckTest : DeweyTest() {
    @Test
    fun `a database missing an index is refused`() {
        transaction(database) { exec("DROP INDEX access_token_user_id") }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), "access_token_user_id")
        assertContains(error.message.orEmpty(), config.sqliteFile.toString())
    }

    @Test
    fun `a database whose foreign key lost its cascade is refused`() {
        // SQLite cannot alter a constraint, so this edits the stored table definition the way an outside tool could
        DriverManager.getConnection(sqliteUrl(config.sqliteFile)).use { connection ->
            connection.createStatement().use {
                val version = it.executeQuery("PRAGMA schema_version").use { rows -> rows.getInt(1) }
                it.execute("PRAGMA writable_schema = ON")
                it.execute(
                    "UPDATE sqlite_master SET sql = replace(sql, 'ON DELETE CASCADE', 'ON DELETE NO ACTION') " +
                        "WHERE name = 'access_token'",
                )
                it.execute("PRAGMA schema_version = ${version + 1}")
                it.execute("PRAGMA writable_schema = OFF")
            }
        }

        val error = assertFailsWith<IllegalStateException> { verifySchema(database, config.sqliteFile) }

        assertContains(error.message.orEmpty(), "onDelete=NO ACTION")
    }

    @Test
    fun `tables that other tools add to the database are left alone`() {
        transaction(database) { exec("CREATE TABLE _litestream_seq (id INTEGER PRIMARY KEY, seq INTEGER)") }

        verifySchema(database, config.sqliteFile)
    }
}
