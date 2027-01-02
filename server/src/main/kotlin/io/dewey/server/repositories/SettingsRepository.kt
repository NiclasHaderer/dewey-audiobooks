package io.dewey.server.repositories

import io.dewey.models.AppSettings
import io.dewey.models.AppSettingsUpdate
import io.dewey.openapi.common.orElse
import io.dewey.server.database.tables.UserSettingsTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.uuid.Uuid

interface SettingsRepository {
    fun get(userId: Uuid): AppSettings

    fun update(
        userId: Uuid,
        update: AppSettingsUpdate,
    ): AppSettings
}

class SettingsRepositoryImpl : SettingsRepository {
    override fun get(userId: Uuid): AppSettings = transaction { stored(userId) }

    override fun update(
        userId: Uuid,
        update: AppSettingsUpdate,
    ): AppSettings =
        transaction {
            val current = stored(userId)
            val updated =
                AppSettings(
                    wholeBookProgress = update.wholeBookProgress.orElse(current.wholeBookProgress),
                    continueListeningWeeks = update.continueListeningWeeks.orElse(current.continueListeningWeeks),
                    autoSleep = update.autoSleep.orElse(current.autoSleep),
                    resetSleepOnActivity = update.resetSleepOnActivity.orElse(current.resetSleepOnActivity),
                    motionSensitivity = update.motionSensitivity.orElse(current.motionSensitivity),
                )
            UserSettingsTable.update({ UserSettingsTable.user eq userId }) {
                it[wholeBookProgress] = updated.wholeBookProgress
                it[continueListeningWeeks] = updated.continueListeningWeeks
                it[autoSleep] = updated.autoSleep
                it[resetSleepOnActivity] = updated.resetSleepOnActivity
                it[motionSensitivity] = updated.motionSensitivity
            }
            updated
        }

    private fun stored(userId: Uuid): AppSettings =
        UserSettingsTable
            .selectAll()
            .where { UserSettingsTable.user eq userId }
            .single()
            .let {
                AppSettings(
                    wholeBookProgress = it[UserSettingsTable.wholeBookProgress],
                    continueListeningWeeks = it[UserSettingsTable.continueListeningWeeks],
                    autoSleep = it[UserSettingsTable.autoSleep],
                    resetSleepOnActivity = it[UserSettingsTable.resetSleepOnActivity],
                    motionSensitivity = it[UserSettingsTable.motionSensitivity],
                )
            }
}
