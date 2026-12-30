package io.dewey.server.database

import io.dewey.server.DeweyTest
import io.dewey.server.database.tables.ServerSettingsTable
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ServerSettingsTableTest : DeweyTest() {
    @Test
    fun `there can only be one row`() {
        for (id in listOf(1, 2)) {
            assertFailsWith<ExposedSQLException>("id $id") {
                transaction(database) { ServerSettingsTable.insert { it[ServerSettingsTable.id] = id } }
            }
        }

        assertEquals(1, transaction(database) { ServerSettingsTable.selectAll().count() })
    }
}
