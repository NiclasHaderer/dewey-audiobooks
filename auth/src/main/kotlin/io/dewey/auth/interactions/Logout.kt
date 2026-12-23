package io.dewey.auth.interactions

import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.utils.sessionId
import io.ktor.server.routing.RoutingContext

interface DeweyLogoutParams

fun RoutingContext.logoutUser(
    params: DeweyLogoutParams,
    body: Unit,
) {
    val config = deweyAuthConfig<Any, Any>()
    call.sessionId(config)?.let(config.sessions::end)
    call.clearSessionCookie(config)
}
