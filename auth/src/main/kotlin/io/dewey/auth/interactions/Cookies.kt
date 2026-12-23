package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.ktor.http.Cookie
import io.ktor.server.application.ApplicationCall
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

const val SESSION_COOKIE = "dewey_session"

// The cookie is only set at login, so it has to outlive a session that is in constant use. The server refuses it once the
// session has ended. Chrome and Firefox cut any longer lifetime down to 400 days.
private val COOKIE_LIFETIME = 400.days

// Clearing a cookie only works if every attribute matches the one that set it, so both go through here.
// Without an explicit path every route that sets a cookie leaves its own copy, and a stale one can win.
private fun ApplicationCall.appendSessionCookie(
    value: String,
    lifetime: Duration,
    config: DeweyAuthConfig<*, *, *>,
) = response.cookies.append(
    Cookie(
        name = SESSION_COOKIE,
        value = value,
        httpOnly = true,
        secure = config.ssl,
        path = config.sessionCookiePath,
        extensions = mapOf("SameSite" to "Strict"),
        maxAge = lifetime.inWholeSeconds.toInt(),
    ),
)

internal fun ApplicationCall.setSessionCookie(
    token: String,
    config: DeweyAuthConfig<*, *, *>,
) = appendSessionCookie(token, COOKIE_LIFETIME, config)

internal fun ApplicationCall.clearSessionCookie(config: DeweyAuthConfig<*, *, *>) =
    appendSessionCookie("", Duration.ZERO, config)
