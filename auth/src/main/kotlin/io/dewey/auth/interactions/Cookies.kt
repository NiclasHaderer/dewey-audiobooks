package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.models.DeweyJwtPair
import io.ktor.http.Cookie
import io.ktor.server.application.ApplicationCall

internal const val ACCESS_COOKIE = "access"
internal const val REFRESH_COOKIE = "refresh"

// Clearing a cookie only works if every attribute matches the one that set it, so both go through here.
// Without an explicit path every route that sets a cookie leaves its own copy, and a stale one can win.
private fun ApplicationCall.appendAuthCookie(
    name: String,
    value: String,
    path: String,
    lifetimeMillis: Long,
    config: DeweyAuthConfig<*, *, *>,
) = response.cookies.append(
    Cookie(
        name = name,
        value = value,
        httpOnly = true,
        secure = config.ssl,
        path = path,
        extensions = mapOf("SameSite" to "Strict"),
        maxAge = (lifetimeMillis / 1000).toInt(),
    ),
)

internal fun ApplicationCall.appendAuthCookies(
    pair: DeweyJwtPair,
    config: DeweyAuthConfig<*, *, *>,
) {
    appendAuthCookie(ACCESS_COOKIE, pair.accessToken, config.accessCookiePath, config.accessTokenExpiryTime, config)
    appendAuthCookie(REFRESH_COOKIE, pair.refreshToken, config.refreshCookiePath, config.refreshTokenExpiryTime, config)
}

internal fun ApplicationCall.clearAuthCookies(config: DeweyAuthConfig<*, *, *>) {
    appendAuthCookie(ACCESS_COOKIE, "", config.accessCookiePath, 0, config)
    appendAuthCookie(REFRESH_COOKIE, "", config.refreshCookiePath, 0, config)
}
