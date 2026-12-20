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

// The Android app's pages are served from http://localhost (androidScheme in capacitor.config.ts), so the WebView
// talks to the server cross-origin and loads it with Chromium's own HTTP stack.
private const val APP_ORIGIN = "http://localhost"

// No credentials are allowed, so a request from the app carries the bearer token and never a cookie, and another page
// that happens to be served from localhost gets nothing it could not get without the token. Ktor's CORS plugin answers
// 403 to any origin it does not know, and behind a reverse proxy without forwarded headers it cannot tell that the web
// app's own requests are same-origin, so it would lock out the web app.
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
            // Chromium keeps a preflight for at most two hours.
            call.response.header(HttpHeaders.AccessControlMaxAge, "7200")
            call.respond(HttpStatusCode.NoContent)
        }
    }

fun Application.configureAppCors() {
    install(AppCors)
}
