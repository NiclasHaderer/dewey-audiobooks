package io.dewey.server.api

import io.dewey.client.models.AppSettings
import io.dewey.client.models.AppSettingsUpdate
import io.dewey.client.models.AutoSleepSettings
import io.dewey.client.models.MotionSensitivity
import io.dewey.openapi.common.Patch
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class AppSettingsTest : DeweyTest() {
    @Test
    fun `settings start at their defaults and are kept per user`() =
        deweyServer {
            register("reader")
            val reader = bearer(login("reader"))
            val admin = bearer(login("admin"))

            val defaults =
                AppSettings(
                    wholeBookProgress = false,
                    continueListeningWeeks = 8,
                    autoSleep = AutoSleepSettings(enabled = false, from = "22:00", to = "07:00", minutes = 15),
                    resetSleepOnActivity = false,
                    motionSensitivity = MotionSensitivity.MEDIUM,
                )
            assertEquals(defaults, api.getAppSettings(reader).body())

            val autoSleep = AutoSleepSettings(enabled = true, from = "21:30", to = "05:00", minutes = 45)
            api.updateAppSettings(AppSettingsUpdate(wholeBookProgress = Patch.Set(true)), reader)
            api.updateAppSettings(AppSettingsUpdate(autoSleep = Patch.Set(autoSleep)), reader)
            api.updateAppSettings(AppSettingsUpdate(resetSleepOnActivity = Patch.Set(true)), reader)
            api.updateAppSettings(AppSettingsUpdate(motionSensitivity = Patch.Set(MotionSensitivity.LOW)), reader)
            val updated = api.updateAppSettings(AppSettingsUpdate(continueListeningWeeks = Patch.Set(2)), reader).body()

            val expected =
                AppSettings(
                    wholeBookProgress = true,
                    continueListeningWeeks = 2,
                    autoSleep = autoSleep,
                    resetSleepOnActivity = true,
                    motionSensitivity = MotionSensitivity.LOW,
                )
            assertEquals(expected, updated)
            assertEquals(expected, api.getAppSettings(reader).body())
            assertEquals(defaults, api.getAppSettings(admin).body())
        }

    @Test
    fun `an automatic sleep timer the app could not run is refused`() =
        deweyServer {
            val admin = bearer(login("admin"))
            val valid = AutoSleepSettings(enabled = true, from = "22:00", to = "06:00", minutes = 30)

            for (invalid in listOf(valid.copy(from = "24:00"), valid.copy(to = "6:00"), valid.copy(minutes = 0))) {
                val response = api.updateAppSettings(AppSettingsUpdate(autoSleep = Patch.Set(invalid)), admin)
                assertEquals(HttpStatusCode.BadRequest, response.status)
            }
        }
}
