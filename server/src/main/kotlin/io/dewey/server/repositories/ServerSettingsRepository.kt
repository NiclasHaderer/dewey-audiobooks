package io.dewey.server.repositories

import io.dewey.models.ServerSettings
import io.dewey.server.database.tables.ServerSettingsTable
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update

interface ServerSettingsRepository {
    fun get(): ServerSettings

    fun update(settings: ServerSettings)

    fun scanCron(): String?

    fun updateScanCron(cron: String?)
}

class ServerSettingsRepositoryImpl : ServerSettingsRepository {
    override fun get(): ServerSettings =
        transaction {
            val row = ServerSettingsTable.select(ServerSettingsTable.allowNewSignups).single()
            ServerSettings(allowNewSignups = row[ServerSettingsTable.allowNewSignups])
        }

    override fun update(settings: ServerSettings) {
        transaction { ServerSettingsTable.update { it[allowNewSignups] = settings.allowNewSignups } }
    }

    override fun scanCron(): String? =
        transaction {
            ServerSettingsTable.select(ServerSettingsTable.scanCron).single()[ServerSettingsTable.scanCron]
        }

    override fun updateScanCron(cron: String?) {
        transaction { ServerSettingsTable.update { it[scanCron] = cron } }
    }
}
