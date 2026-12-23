package io.dewey.server.api

import io.dewey.models.ApiVersion
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.plugins.OpenAPIConfigurationKey
import io.dewey.server.config.DeweyConfig
import io.ktor.server.routing.Routing
import org.koin.ktor.ext.inject

fun Routing.versionRouting() {
    val config by inject<DeweyConfig>()

    get<Api.Version, ApiVersion> {
        ApiVersion(
            version = call.application.attributes[OpenAPIConfigurationKey].apiVersion,
            release = config.release,
        )
    }
}
