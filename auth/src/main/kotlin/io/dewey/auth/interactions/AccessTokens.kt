package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.models.DeweyDatabaseUser
import io.dewey.auth.models.DeweyJwtTypes
import io.dewey.auth.utils.DeweyPrincipal
import io.dewey.auth.utils.deweyPrincipal
import io.dewey.auth.utils.passwordMatches
import io.dewey.auth.utils.signJwt
import io.dewey.auth.withUserMutation
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

// [block] runs under the lock a password change takes and only if none happened since the password was checked, so a
// token created here cannot outlive a concurrent change that revokes every token of the user
suspend fun <T> RoutingContext.withConfirmedPassword(
    password: String,
    block: () -> T,
): T {
    val principal = deweyPrincipal<DeweyPrincipal>()
    val config = deweyAuthConfig<Any, Any>()
    val user = config.getUserById(principal.userId) ?: throw ErrorResponse.notFound("User", principal.userId)
    if (!passwordMatches(password, user)) throw ErrorResponse.userError("Wrong password")
    return withUserMutation {
        requirePasswordUnchanged(user, config)
        block()
    }
}

internal fun requirePasswordUnchanged(
    checked: DeweyDatabaseUser,
    config: DeweyAuthConfig<*, *, *>,
) {
    if (config.getUserById(checked.id)?.tokenVersion != checked.tokenVersion) {
        throw ErrorResponse.conflict("The password was changed in the meantime")
    }
}

// A password is checked outside the lock that a change of it takes, so whatever is handed out for it checks again inside
internal fun requirePasswordUnchanged(
    checked: DeweyDatabaseUser,
    config: DeweyAuthConfig<*, *, *>,
) {
    if (config.getUserById(checked.id)?.tokenVersion != checked.tokenVersion) {
        throw ErrorResponse.conflict("The password was changed in the meantime")
    }
}

fun RoutingContext.issueAccessToken(
    userId: Uuid,
    tokenId: Uuid,
    expiresAt: Instant?,
): String {
    val config = deweyAuthConfig<Any, Any>()
    val user = config.getUserById(userId) ?: throw ErrorResponse.notFound("User", userId)
    return signJwt(user, DeweyJwtTypes.AccessToken, tokenId, expiresAt, config)
}
