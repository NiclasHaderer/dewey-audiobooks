package io.dewey.server.api

import io.dewey.models.ServerSettings
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.put
import io.dewey.server.repositories.ServerSettingsRepository
import io.ktor.server.routing.Routing
import org.koin.ktor.ext.inject

fun Routing.serverSettingsRouting() {
    val settings by inject<ServerSettingsRepository>()

    get<Api.Settings, ServerSettings> { settings.get() }

    put<Api.Settings, ServerSettings, ServerSettings> { _, changed ->
        settings.update(changed)
        settings.get()
    }
}
