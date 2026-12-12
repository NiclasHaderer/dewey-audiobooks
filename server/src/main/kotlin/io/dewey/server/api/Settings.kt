package io.dewey.server.api

import io.dewey.models.AppSettings
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.put
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.repositories.SettingsRepository
import io.ktor.server.routing.Routing
import org.koin.ktor.ext.inject

fun Routing.settingsRouting() {
    val settings by inject<SettingsRepository>()

    get<Api.Me.Settings, AppSettings> { settings.get(deweyPrincipal().userId) }

    put<Api.Me.Settings, AppSettings, AppSettings> { _, body -> settings.set(deweyPrincipal().userId, body) }
}
