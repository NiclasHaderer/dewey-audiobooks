package io.dewey.server.api

import io.dewey.models.LoginSession
import io.dewey.openapi.ktor.delete
import io.dewey.openapi.ktor.get
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.repositories.SessionRepository
import io.ktor.server.routing.Routing
import org.koin.ktor.ext.inject

fun Routing.sessionRouting() {
    val sessions by inject<SessionRepository>()

    get<Api.Auth.User.Sessions, List<LoginSession>> { sessions.list(deweyPrincipal().userId) }

    delete<Api.Auth.User.Sessions.Id, Unit, Unit> { route, _ -> sessions.end(deweyPrincipal().userId, route.id) }
}
