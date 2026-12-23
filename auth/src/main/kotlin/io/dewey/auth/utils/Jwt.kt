package io.dewey.auth.utils

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.interfaces.Payload
import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.bearerFromHeaderOrCookie
import io.dewey.auth.models.DeweyDatabaseUser
import io.dewey.auth.models.DeweyJwtTypes
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.userAgent
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Date
import kotlin.time.Instant
import kotlin.uuid.Uuid

// The token never expires by itself, because its session decides how long it is good for
fun ApplicationCall.startSession(
    user: DeweyDatabaseUser,
    config: DeweyAuthConfig<*, *, *>,
): String {
    val sessionId = config.sessions.start(user.id, request.userAgent())
    return signJwt(user, DeweyJwtTypes.Session, sessionId, expiresAt = null, config)
}

// Null without a session token, or with one this server did not sign
internal fun ApplicationCall.sessionId(config: DeweyAuthConfig<*, *, *>): Uuid? {
    val token = (bearerFromHeaderOrCookie(this) as? HttpAuthHeader.Single)?.blob ?: return null
    val payload =
        try {
            config.verifierFor(JWT.decode(token).keyId)?.verify(token)
        } catch (_: JWTVerificationException) {
            null
        }
    return payload?.takeIf { it.getClaim(TYPE_CLAIM).asString() == DeweyJwtTypes.Session.type }?.let(::revocableId)
}

private const val TYPE_CLAIM = "type"
private const val REVOCABLE_ID_CLAIM = "tid"

// Every token carries the id of the session or access token row it stands for, and is worth nothing once that is gone
internal fun signJwt(
    user: DeweyDatabaseUser,
    type: DeweyJwtTypes,
    revocableId: Uuid,
    expiresAt: Instant?,
    config: DeweyAuthConfig<*, *, *>,
): String {
    val keyPair = config.keyPairs[config.activeKeyId]!!
    return JWT
        .create()
        .withIssuer(config.issuer)
        .withKeyId(config.activeKeyId)
        .withClaim("sub", user.id.toString())
        .withClaim(TYPE_CLAIM, type.type)
        .withClaim(REVOCABLE_ID_CLAIM, revocableId.toString())
        .apply { if (expiresAt != null) withExpiresAt(Date(expiresAt.toEpochMilliseconds())) }
        .sign(Algorithm.RSA256(keyPair.public as RSAPublicKey, keyPair.private as RSAPrivateKey))
}

private fun revocableId(payload: Payload): Uuid? = uuidClaim(payload, REVOCABLE_ID_CLAIM)

private fun uuidClaim(
    payload: Payload,
    name: String,
): Uuid? = payload.getClaim(name).asString()?.let { Uuid.parseOrNull(it) }

// Null for every other type of token
internal fun accessTokenId(payload: Payload): Uuid? =
    revocableId(payload).takeIf { payload.getClaim(TYPE_CLAIM).asString() == DeweyJwtTypes.AccessToken.type }

// The user named by a signature-verified token, or null if the type is wrong, the user is gone or the session has ended
internal fun DeweyAuthConfig<*, *, *>.userForToken(
    payload: Payload,
    type: DeweyJwtTypes,
): DeweyDatabaseUser? {
    if (payload.getClaim(TYPE_CLAIM).asString() != type.type) return null
    if (type == DeweyJwtTypes.Session && revocableId(payload)?.let(sessions::recordUse) != true) return null
    return uuidClaim(payload, "sub")?.let(getUserById)
}
