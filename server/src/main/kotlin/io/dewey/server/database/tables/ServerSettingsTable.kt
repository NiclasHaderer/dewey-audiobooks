package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq

/** A single row, which the migration that creates the table inserts */
object ServerSettingsTable : Table("server_settings") {
    // The only id there can be, so a second row is refused
    val id = integer("id").check { it eq 1 }
    val scanCron = text("scan_cron").nullable()
    val allowNewSignups = bool("allow_new_signups").default(false)

    override val primaryKey = PrimaryKey(id)
}
