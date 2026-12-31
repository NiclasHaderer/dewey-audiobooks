package io.dewey.server.database.tables

import io.dewey.models.AutoSleepSettings
import io.dewey.models.MotionSensitivity
import io.dewey.server.database.extensions.json
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

object UserSettingsTable : Table("user_settings") {
    val user = reference("user_id", UserTable, onDelete = ReferenceOption.CASCADE)
    val wholeBookProgress = bool("whole_book_progress").default(false)
    val continueListeningWeeks = integer("continue_listening_weeks").default(8)
    val autoSleep =
        json<AutoSleepSettings>("auto_sleep")
            .default(AutoSleepSettings(enabled = false, from = "22:00", to = "07:00", minutes = 15))
    val resetSleepOnActivity = bool("reset_sleep_on_activity").default(false)
    val motionSensitivity =
        enumerationByName<MotionSensitivity>("motion_sensitivity", 16).default(MotionSensitivity.MEDIUM)

    override val primaryKey = PrimaryKey(user)
}
