package io.dewey.server.plugins

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.response.header
import io.ktor.server.response.respond

private const val APP_ORIGIN = "http://localhost"

// The Android app runs on http://localhost, not on the server's address. The WebView blocks its requests unless the
// server says that localhost is allowed.
//
// Don't replace this with Ktor's CORS plugin. It rejects every origin it doesn't know, and behind a reverse proxy that
// can include our own web app.
private val AppCors =
    createApplicationPlugin("AppCors") {
        onCall { call ->
            if (call.request.header(HttpHeaders.Origin) != APP_ORIGIN) return@onCall
            call.response.header(HttpHeaders.AccessControlAllowOrigin, APP_ORIGIN)
            call.response.header(HttpHeaders.Vary, HttpHeaders.Origin)
            if (
                call.request.httpMethod != HttpMethod.Options ||
                call.request.header(HttpHeaders.AccessControlRequestMethod) == null
            ) {
                return@onCall
            }
            call.response.header(HttpHeaders.AccessControlAllowMethods, "GET, POST, PUT, PATCH, DELETE")
            call.response.header(HttpHeaders.AccessControlAllowHeaders, "Authorization, Content-Type")
            call.response.header(HttpHeaders.AccessControlMaxAge, "7200")
            call.respond(HttpStatusCode.NoContent)
        }
    }

fun Application.configureAppCors() {
    install(AppCors)
}
