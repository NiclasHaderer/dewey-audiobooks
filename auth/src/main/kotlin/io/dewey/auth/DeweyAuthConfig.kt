package io.dewey.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import io.dewey.auth.interactions.SESSION_COOKIE
import io.dewey.auth.models.DeweyDatabaseUser
import io.dewey.auth.models.DeweyJwtTypes
import io.dewey.auth.models.DeweyRegisteredUser
import io.dewey.auth.models.MAX_USERNAME_LENGTH
import io.dewey.auth.utils.DeweyPrincipal
import io.dewey.auth.utils.PasswordThrottle
import io.dewey.auth.utils.accessTokenId
import io.dewey.auth.utils.userForToken
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.http.parseHeaderValue
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.routing.RoutingContext
import io.ktor.util.AttributeKey
import java.security.KeyPair
import java.security.interfaces.RSAPublicKey
import kotlin.uuid.Uuid

internal typealias KeyId = String

class DeweyAccessToken<out PERMISSIONS>(
    val id: Uuid,
    val permissions: PERMISSIONS,
)

/** [keptSession] stays logged in even when [endSessions] is set. */
class DeweyPasswordUpdate(
    val passwordHash: String,
    val endSessions: Boolean,
    val keptSession: Uuid?,
    val revokeAccessTokens: Boolean,
)

// The access token is null for a login session
internal typealias GetPrincipal<TOKEN_PERMISSIONS> =
    ApplicationCall.(
        user: DeweyDatabaseUser,
        accessToken: DeweyAccessToken<TOKEN_PERMISSIONS>?,
        setError: (error: ErrorResponse) -> Unit,
    ) -> DeweyPrincipal?

internal typealias AuthHeaderProvider = (call: ApplicationCall) -> HttpAuthHeader?

const val BEARER_SUBPROTOCOL = "dewey.bearer"

// A browser can't put headers on a WebSocket handshake, so it offers the token as the second subprotocol,
// new WebSocket(url, ["dewey.bearer", token]). The handshake has to name a subprotocol the browser offered,
// or the browser drops the connection, so the marker is echoed and the token is not. An open socket authenticates again
// on every message, long after the handshake answer went out, so only the handshake can echo it.
private fun ApplicationCall.bearerFromSubprotocol(): HttpAuthHeader? {
    val offered = request.headers[HttpHeaders.SecWebSocketProtocol]?.let(::parseHeaderValue)?.map { it.value }
    if (offered?.firstOrNull() != BEARER_SUBPROTOCOL) return null
    val token = offered.getOrNull(1) ?: return null
    if (!response.isCommitted) response.headers.append(HttpHeaders.SecWebSocketProtocol, BEARER_SUBPROTOCOL)
    return HttpAuthHeader.Single("Bearer", token)
}

val bearerFromHeader: AuthHeaderProvider =
    { call -> runCatching { call.request.parseAuthorizationHeader() }.getOrNull() ?: call.bearerFromSubprotocol() }

// Falls back to a cookie so browser-native requests (<img src>, <audio src>) that can't set headers still authenticate.
val bearerFromHeaderOrCookie: AuthHeaderProvider =
    { call ->
        bearerFromHeader(call) ?: call.request.cookies[SESSION_COOKIE]?.let { HttpAuthHeader.Single("Bearer", it) }
    }

internal val PLUGIN_CONFIG_KEY = AttributeKey<DeweyAuthConfig<*, *, *>>("DeweyAuthPlugin")

internal fun <PERMISSIONS, UPDATE_PERMISSIONS> RoutingContext.deweyAuthConfig():
    DeweyAuthConfig<PERMISSIONS, UPDATE_PERMISSIONS, *> {
    if (!call.attributes.contains(PLUGIN_CONFIG_KEY)) {
        throw IllegalStateException("DeweyAuthPlugin not installed")
    }

    @Suppress("UNCHECKED_CAST")
    return call.attributes[PLUGIN_CONFIG_KEY] as DeweyAuthConfig<PERMISSIONS, UPDATE_PERMISSIONS, *>
}

private val JWT_VALIDATION_FAILED = AttributeKey<ErrorResponse>("JWT_VALIDATION_FAILED")

class DeweyAuthConfig<PERMISSIONS, UPDATE_PERMISSIONS, TOKEN_PERMISSIONS>(
    val ssl: Boolean = true,
    val trustedProxies: Int = 0,
    val firstUserIsAdmin: Boolean = true,
    val realm: String? = null,
    val keyPairs: Map<KeyId, KeyPair>,
    val activeKeyId: KeyId,
    val issuer: String,
    val sessionCookiePath: String,
    val guards: Map<String, GetPrincipal<TOKEN_PERMISSIONS>>,
    val guardAuthHeaders: Map<String, AuthHeaderProvider>,
    val getUserByUsername: (username: String) -> DeweyDatabaseUser?,
    val allowNewSignups: () -> Boolean,
    val getUserById: (id: Uuid) -> DeweyDatabaseUser?,
    val isFirstUser: () -> Boolean,
    val createUser: (registeredUser: DeweyRegisteredUser, permissions: UPDATE_PERMISSIONS?) -> DeweyDatabaseUser,
    val listAllUsers: () -> List<DeweyDatabaseUser>,
    val deleteUser: (user: DeweyDatabaseUser) -> Unit,
    val renameUser: (user: DeweyDatabaseUser, newName: String) -> DeweyDatabaseUser,
    val updatePassword: (user: DeweyDatabaseUser, update: DeweyPasswordUpdate) -> DeweyDatabaseUser,
    val updateUserPermissions: (user: DeweyDatabaseUser, newPermissions: UPDATE_PERMISSIONS) -> DeweyDatabaseUser,
    val passwordMeetsRequirements: (password: String) -> Pair<Boolean, String?>,
    val usernameMeetsRequirements: (username: String) -> Pair<Boolean, String?>,
    val getUserPermissions: RoutingContext.(user: DeweyDatabaseUser) -> PERMISSIONS,
    private val getAccessToken: (tokenId: Uuid) -> TOKEN_PERMISSIONS?,
    internal val sessions: DeweySessions,
) {
    internal val loginThrottle = PasswordThrottle()

    // Separate, so guesses at the login never stop a logged-in user from changing the password
    internal val confirmationThrottle = PasswordThrottle()

    // The signing keys are in memory, so tokens are verified directly instead of going through the JWKS endpoint
    internal fun verifierFor(keyId: KeyId?): JWTVerifier? {
        val keyPair = keyPairs[keyId] ?: return null
        return JWT
            .require(Algorithm.RSA256(keyPair.public as RSAPublicKey, null))
            .withIssuer(issuer)
            .build()
    }

    internal fun Application.applyGuards() {
        install(Authentication) {
            guards.forEach { (guard, getPrincipal) ->
                jwt(guard) {
                    if (this@DeweyAuthConfig.realm != null) {
                        realm = this@DeweyAuthConfig.realm
                    }

                    guardAuthHeaders[guard]?.let { provider -> authHeader { call -> provider(call) } }

                    verifier { authHeader ->
                        val token = (authHeader as? HttpAuthHeader.Single)?.blob ?: return@verifier null
                        verifierFor(runCatching { JWT.decode(token).keyId }.getOrNull())
                    }

                    // The token of a login session, or an access token the user created for a script
                    validate { jwtCredential ->
                        fun invalid(): Nothing? {
                            attributes.put(JWT_VALIDATION_FAILED, ErrorResponse.unauthorized("JWT is not valid"))
                            return null
                        }

                        val payload = jwtCredential.payload
                        val tokenId = accessTokenId(payload)
                        val type = if (tokenId == null) DeweyJwtTypes.Session else DeweyJwtTypes.AccessToken
                        val user = userForToken(payload, type) ?: return@validate invalid()
                        val accessToken =
                            tokenId?.let { id ->
                                DeweyAccessToken(id, getAccessToken(id) ?: return@validate invalid())
                            }
                        getPrincipal(user, accessToken) { error -> attributes.put(JWT_VALIDATION_FAILED, error) }
                    }

                    challenge { _, _ ->
                        throw call.attributes.getOrNull(JWT_VALIDATION_FAILED)
                            ?: ErrorResponse.unauthorized("Unknown JWT error")
                    }
                }
            }
        }
    }
}

class DeweyAuthConfigBuilder<PERMISSIONS, UPDATE_PERMISSIONS, TOKEN_PERMISSIONS> {
    var ssl = true
    var trustedProxies = 0

    // Default user settings
    var firstUserIsAdmin = true
    var realm: String? = null

    // Key pairs
    val keyPairs: MutableMap<KeyId, KeyPair> = mutableMapOf()
    lateinit var activeKeyId: KeyId

    // Application paths
    lateinit var issuer: String

    // The narrowest path that covers every route reading the cookie, so it is sent nowhere else
    lateinit var sessionCookiePath: String

    // Functionality
    private lateinit var getUserByUsername: (username: String) -> DeweyDatabaseUser?
    private lateinit var allowNewSignups: () -> Boolean
    private lateinit var getUserById: (id: Uuid) -> DeweyDatabaseUser?
    private lateinit var isFirstUser: () -> Boolean
    private lateinit var createUser:
        (registeredUser: DeweyRegisteredUser, permissions: UPDATE_PERMISSIONS?) -> DeweyDatabaseUser
    private lateinit var listAllUsers: () -> List<DeweyDatabaseUser>
    private lateinit var deleteUser: (user: DeweyDatabaseUser) -> Unit
    private lateinit var renameUser: (user: DeweyDatabaseUser, newName: String) -> DeweyDatabaseUser
    private lateinit var updatePassword: (user: DeweyDatabaseUser, update: DeweyPasswordUpdate) -> DeweyDatabaseUser
    private lateinit var updateUserPermissions:
        (user: DeweyDatabaseUser, newPermissions: UPDATE_PERMISSIONS) -> DeweyDatabaseUser
    private lateinit var getUserPermissions: RoutingContext.(user: DeweyDatabaseUser) -> PERMISSIONS
    private var passwordMeetsRequirements: (password: String) -> Pair<Boolean, String?> = { password ->
        if (password.length < 6) {
            Pair(false, "Password must be at least 6 characters long")
        } else {
            Pair(true, null)
        }
    }
    private var usernameMeetsRequirements: (username: String) -> Pair<Boolean, String?> = { username ->
        if (username.length < 3) {
            Pair(false, "Username must be at least 3 characters long")
        } else if (username.length > MAX_USERNAME_LENGTH) {
            Pair(false, "Username must be at most $MAX_USERNAME_LENGTH characters long")
        } else if (!username.matches(Regex("^[a-zA-Z0-9_-]*$"))) {
            Pair(false, "Username must be alphanumeric, including - and _")
        } else {
            Pair(true, null)
        }
    }
    private lateinit var getAccessToken: (tokenId: Uuid) -> TOKEN_PERMISSIONS?
    lateinit var sessions: DeweySessions

    // Guards
    private val guards = mutableMapOf<String, GetPrincipal<TOKEN_PERMISSIONS>>()
    private val guardAuthHeaders = mutableMapOf<String, AuthHeaderProvider>()

    // A guard that refuses access tokens lets only a password login through. Forbidden rather than unauthorized: the
    // token is valid, it is just not allowed here, and logging in again with it would not help.
    fun configureGuard(
        guard: String,
        authHeader: AuthHeaderProvider? = null,
        refuseAccessTokens: Boolean = false,
        getPrincipal: GetPrincipal<TOKEN_PERMISSIONS>,
    ) {
        guards[guard] =
            if (!refuseAccessTokens) {
                getPrincipal
            } else {
                { user, accessToken, setError ->
                    if (accessToken != null) {
                        setError(
                            ErrorResponse.forbidden(
                                "An access token cannot do this, log in with your password instead",
                            ),
                        )
                        null
                    } else {
                        getPrincipal(user, null, setError)
                    }
                }
            }
        if (authHeader != null) guardAuthHeaders[guard] = authHeader
    }

    // Builder
    fun build(): DeweyAuthConfig<PERMISSIONS, UPDATE_PERMISSIONS, TOKEN_PERMISSIONS> {
        keyPairs.values.forEach { keyPair ->
            require(keyPair.public.algorithm == "RSA") { "KeyPair ${keyPair.public} is not a RSA key pair" }
        }
        require(keyPairs.isNotEmpty()) { "No key pairs configured" }
        require(keyPairs.containsKey(activeKeyId)) { "Active key ID '$activeKeyId' not found in key pairs" }

        return DeweyAuthConfig(
            ssl = ssl,
            trustedProxies = trustedProxies,
            firstUserIsAdmin = firstUserIsAdmin,
            realm = realm,
            keyPairs = keyPairs,
            activeKeyId = activeKeyId,
            issuer = issuer,
            sessionCookiePath = sessionCookiePath,
            guards = guards.toMap(),
            guardAuthHeaders = guardAuthHeaders.toMap(),
            getUserByUsername = getUserByUsername,
            allowNewSignups = allowNewSignups,
            getUserById = getUserById,
            isFirstUser = isFirstUser,
            createUser = createUser,
            listAllUsers = listAllUsers,
            deleteUser = deleteUser,
            renameUser = renameUser,
            updatePassword = updatePassword,
            updateUserPermissions = updateUserPermissions,
            passwordMeetsRequirements = passwordMeetsRequirements,
            usernameMeetsRequirements = usernameMeetsRequirements,
            getUserPermissions = getUserPermissions,
            getAccessToken = getAccessToken,
            sessions = sessions,
        )
    }

    // Operations
    fun getUserByUsername(getUserByUsername: (username: String) -> DeweyDatabaseUser?) {
        this.getUserByUsername = getUserByUsername
    }

    fun allowNewSignups(allowNewSignups: () -> Boolean) {
        this.allowNewSignups = allowNewSignups
    }

    /** The permissions of a token, null once it was revoked. Called on every request made with one. */
    fun getAccessToken(getAccessToken: (tokenId: Uuid) -> TOKEN_PERMISSIONS?) {
        this.getAccessToken = getAccessToken
    }

    fun getUserById(getUserById: (id: Uuid) -> DeweyDatabaseUser?) {
        this.getUserById = getUserById
    }

    fun isFirstUser(isFirstUser: () -> Boolean) {
        this.isFirstUser = isFirstUser
    }

    /** Has to create the user and grant the permissions together or not at all. */
    fun createUser(
        createUser: (registeredUser: DeweyRegisteredUser, permissions: UPDATE_PERMISSIONS?) -> DeweyDatabaseUser,
    ) {
        this.createUser = createUser
    }

    fun listAllUsers(listAllUsers: () -> List<DeweyDatabaseUser>) {
        this.listAllUsers = listAllUsers
    }

    fun deleteUser(deleteUser: (user: DeweyDatabaseUser) -> Unit) {
        this.deleteUser = deleteUser
    }

    fun renameUser(renameUser: (user: DeweyDatabaseUser, newName: String) -> DeweyDatabaseUser) {
        this.renameUser = renameUser
    }

    fun updatePassword(updatePassword: (user: DeweyDatabaseUser, update: DeweyPasswordUpdate) -> DeweyDatabaseUser) {
        this.updatePassword = updatePassword
    }

    fun updateUserPermissions(
        updateUserPermissions: (user: DeweyDatabaseUser, newPermissions: UPDATE_PERMISSIONS) -> DeweyDatabaseUser,
    ) {
        this.updateUserPermissions = updateUserPermissions
    }

    fun getUserPermissions(getUserPermissions: RoutingContext.(user: DeweyDatabaseUser) -> PERMISSIONS) {
        this.getUserPermissions = getUserPermissions
    }

    fun passwordMeetsRequirements(passwordMeetsRequirements: (password: String) -> Pair<Boolean, String?>) {
        this.passwordMeetsRequirements = passwordMeetsRequirements
    }

    fun usernameMeetsRequirements(usernameMeetsRequirements: (username: String) -> Pair<Boolean, String?>) {
        this.usernameMeetsRequirements = usernameMeetsRequirements
    }
}
