package io.dewey.server.api

import io.dewey.client.models.AppSettings
import io.dewey.client.models.AppSettingsUpdate
import io.dewey.openapi.common.Patch
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import kotlin.test.Test
import kotlin.test.assertEquals

class AppSettingsTest : DeweyTest() {
    @Test
    fun `settings start at their defaults and are kept per user`() =
        deweyServer {
            register("reader")
            val reader = bearer(login("reader"))
            val admin = bearer(login("admin"))

            assertEquals(AppSettings(wholeBookProgress = false), api.getAppSettings(reader).body())

            val updated = api.updateAppSettings(AppSettingsUpdate(wholeBookProgress = Patch.Set(true)), reader).body()

            assertEquals(AppSettings(wholeBookProgress = true), updated)
            assertEquals(AppSettings(wholeBookProgress = true), api.getAppSettings(reader).body())
            assertEquals(AppSettings(wholeBookProgress = false), api.getAppSettings(admin).body())
        }

    @Test
    fun `an update leaves the settings it does not name alone`() =
        deweyServer {
            val admin = bearer(login("admin"))
            api.updateAppSettings(AppSettingsUpdate(wholeBookProgress = Patch.Set(true)), admin)

            assertEquals(
                AppSettings(wholeBookProgress = true),
                api.updateAppSettings(AppSettingsUpdate(), admin).body(),
            )
        }
}
