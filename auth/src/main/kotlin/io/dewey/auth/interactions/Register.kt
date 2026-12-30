package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.models.DeweyRegisterUser
import io.dewey.auth.models.DeweyRegisteredUser
import io.dewey.auth.models.DeweyRegistration
import io.dewey.auth.models.DeweyUser
import io.dewey.auth.utils.wrap
import io.dewey.auth.withUserMutation
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext

interface DeweyRegisterParams

fun RoutingContext.getRegistration(params: DeweyRegisterParams): DeweyRegistration =
    deweyAuthConfig<Any, Any>().registration()

// Without any user there is no admin who could create the first one
private fun DeweyAuthConfig<*, *, *>.registration(): DeweyRegistration {
    val firstUser = isFirstUser()
    return DeweyRegistration(open = firstUser || allowNewSignups(), firstUser = firstUser)
}

private fun DeweyAuthConfig<*, *, *>.requireOpenRegistration() {
    if (!registration().open) {
        throw ErrorResponse.userError("Registration is closed, ask an admin to create an account for you")
    }
}

suspend fun RoutingContext.registerUser(
    params: DeweyRegisterParams,
    user: DeweyRegisterUser,
): DeweyUser {
    val config = deweyAuthConfig<Any, Any>()

    config.requireOpenRegistration()
    val passwordHash = config.hashNewAccount(user.username, user.password)

    return withUserMutation {
        // While the password was hashed, someone else can have become the first user, which closes the registration
        config.requireOpenRegistration()
        val isAdmin = config.firstUserIsAdmin && config.isFirstUser()
        config
            .createUser(
                DeweyRegisteredUser(username = user.username, passwordHash = passwordHash, admin = isAdmin),
                null,
            ).wrap()
    }
}
