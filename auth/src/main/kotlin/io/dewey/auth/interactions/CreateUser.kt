package io.dewey.auth.interactions

import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.models.DeweyCreateUser
import io.dewey.auth.models.DeweyRegisteredUser
import io.dewey.auth.models.DeweyUser
import io.dewey.auth.utils.DeweyPrincipal
import io.dewey.auth.utils.deweyPrincipal
import io.dewey.auth.utils.wrap
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext

interface DeweyCreateUserParams

suspend fun <UPDATE_PERMISSIONS> RoutingContext.createUser(
    params: DeweyCreateUserParams,
    user: DeweyCreateUser<UPDATE_PERMISSIONS>,
): DeweyUser {
    val config = deweyAuthConfig<Any, UPDATE_PERMISSIONS>()

    if (!deweyPrincipal<DeweyPrincipal>().permissions.isAdmin) {
        throw ErrorResponse.forbidden("Only admins can create users")
    }

    val confirmed = confirmPassword(user.currentPassword)
    val passwordHash = config.hashNewAccount(user.username, user.password)

    return whilePasswordUnchanged(confirmed) {
        config
            .createUser(
                DeweyRegisteredUser(username = user.username, passwordHash = passwordHash, admin = false),
                user.permissions,
            ).wrap()
    }
}
