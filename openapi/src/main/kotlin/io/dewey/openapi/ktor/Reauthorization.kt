package io.dewey.openapi.ktor

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.AuthenticationProvider
import io.ktor.server.auth.principal
import io.ktor.util.AttributeKey

@PublishedApi
internal val PrincipalAfterBodyKey = AttributeKey<Any>("openapi.principalAfterBody")

/** Read this instead of Ktor's `principal()`, which is from before the body arrived. */
inline fun <reified T : Any> ApplicationCall.currentPrincipal(): T? =
    (attributes.getOrNull(PrincipalAfterBodyKey) ?: principal<T>()) as? T

// Ktor authenticates once the headers are in, but a client can hold back the body until its rights are revoked
@PublishedApi
internal suspend fun AuthenticationProvider.reauthorize(call: ApplicationCall) {
    val principal =
        authenticateAgain(call)
            ?: throw ErrorResponse.unauthorized("Your access changed while the request was being sent, send it again")
    call.attributes.put(PrincipalAfterBodyKey, principal)
}
