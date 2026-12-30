package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert

class `07_ADD_SERVER_SETTINGS` : Migration() {
    private object ServerSettings : Table("server_settings") {
        val id = integer("id").check { it eq 1 }
        val scanCron = text("scan_cron").nullable()
        override val primaryKey = PrimaryKey(id)
    }

    override fun migrate() {
        SchemaUtils.create(ServerSettings)
        ServerSettings.insert {
            it[id] = 1
            // Not between 2 and 3, which many time zones skip on the night the clocks go forward
            it[scanCron] = "0 4 * * *"
        }
    }
}
