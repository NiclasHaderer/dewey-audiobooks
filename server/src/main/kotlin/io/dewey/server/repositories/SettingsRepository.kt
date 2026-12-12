package io.dewey.server.repositories

import io.dewey.models.AppSettings
import io.dewey.server.database.tables.UserSettingsTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.uuid.Uuid

interface SettingsRepository {
    fun get(userId: Uuid): AppSettings

    fun set(
        userId: Uuid,
        settings: AppSettings,
    ): AppSettings
}

class SettingsRepositoryImpl : SettingsRepository {
    override fun get(userId: Uuid): AppSettings =
        transaction {
            UserSettingsTable
                .selectAll()
                .where { UserSettingsTable.user eq userId }
                .singleOrNull()
                ?.let { AppSettings(wholeBookProgress = it[UserSettingsTable.wholeBookProgress]) }
                ?: AppSettings()
        }

    override fun set(
        userId: Uuid,
        settings: AppSettings,
    ): AppSettings {
        transaction {
            UserSettingsTable.upsert {
                it[user] = userId
                it[wholeBookProgress] = settings.wholeBookProgress
            }
        }
        return settings
    }
}
