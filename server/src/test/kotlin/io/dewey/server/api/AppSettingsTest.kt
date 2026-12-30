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

            val defaults = AppSettings(wholeBookProgress = false, continueListeningWeeks = 8)
            assertEquals(defaults, api.getAppSettings(reader).body())

            api.updateAppSettings(AppSettingsUpdate(wholeBookProgress = Patch.Set(true)), reader)
            val updated = api.updateAppSettings(AppSettingsUpdate(continueListeningWeeks = Patch.Set(2)), reader).body()

            val expected = AppSettings(wholeBookProgress = true, continueListeningWeeks = 2)
            assertEquals(expected, updated)
            assertEquals(expected, api.getAppSettings(reader).body())
            assertEquals(defaults, api.getAppSettings(admin).body())
        }

    @Test
    fun `continue listening cannot be shorter than a week`() =
        deweyServer {
            val admin = bearer(login("admin"))

            val refused = api.updateAppSettings(AppSettingsUpdate(continueListeningWeeks = Patch.Set(0)), admin)

            assertEquals(HttpStatusCode.BadRequest, refused.status)
            assertEquals(8, api.getAppSettings(admin).body().continueListeningWeeks)
        }
}
