package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.models.DeweyDatabaseUser
import io.dewey.auth.utils.DeweyPrincipal
import io.dewey.auth.utils.deweyPrincipal
import io.dewey.auth.utils.passwordMatches
import io.dewey.auth.withUserMutation
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext

/** Runs [block] once the logged-in user has confirmed it with their own password. */
suspend fun <T> RoutingContext.withConfirmedPassword(
    password: String,
    block: () -> T,
): T = whilePasswordUnchanged(confirmPassword(password), block)

/** For work between the check and the change, such as hashing, that nobody should cause without the password. */
internal suspend fun RoutingContext.confirmPassword(password: String): DeweyDatabaseUser {
    val principal = deweyPrincipal<DeweyPrincipal>()
    val config = deweyAuthConfig<Any, Any>()
    val user = config.getUserById(principal.userId) ?: throw ErrorResponse.notFound("User", principal.userId)
    if (!config.passwordMatches(password, user)) throw ErrorResponse.userError("Wrong password")
    return user
}

// Takes the lock a password change takes, so nothing confirmed with the old password happens after it was changed
internal fun <T> RoutingContext.whilePasswordUnchanged(
    confirmed: DeweyDatabaseUser,
    block: () -> T,
): T =
    withUserMutation {
        requirePasswordUnchanged(confirmed, deweyAuthConfig<Any, Any>())
        block()
    }

// A password is checked outside the lock that a change of it takes, so whatever is done with it checks again inside
internal fun requirePasswordUnchanged(
    checked: DeweyDatabaseUser,
    config: DeweyAuthConfig<*, *, *>,
) {
    if (config.getUserById(checked.id)?.tokenVersion != checked.tokenVersion) {
        throw ErrorResponse.conflict("The password was changed in the meantime")
    }
}
