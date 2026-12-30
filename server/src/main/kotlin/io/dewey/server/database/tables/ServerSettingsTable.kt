package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.Table

/** A single row, which the migration that creates the table inserts */
object ServerSettingsTable : Table("server_settings") {
    val id = integer("id")
    val scanCron = text("scan_cron").nullable()

    override val primaryKey = PrimaryKey(id)
}
