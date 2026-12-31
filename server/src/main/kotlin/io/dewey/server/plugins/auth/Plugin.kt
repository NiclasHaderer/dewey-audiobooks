package io.dewey.server.plugins.auth

import io.dewey.auth.DeweyAuthenticationPlugin
import io.dewey.auth.bearerFromHeader
import io.dewey.auth.bearerFromHeaderOrCookie
import io.dewey.auth.models.DeweyDatabaseUser
import io.dewey.models.AccessTokenPermissions
import io.dewey.models.UpdateUserPermissions
import io.dewey.models.UserPermissions
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.api.Api
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.extensions.rejectDuplicate
import io.dewey.server.database.tables.AccessTokenTable
import io.dewey.server.database.tables.LibraryTable
import io.dewey.server.database.tables.LibraryUserTable
import io.dewey.server.database.tables.SessionTable
import io.dewey.server.database.tables.UserRow
import io.dewey.server.database.tables.UserTable
import io.dewey.server.database.tables.insert
import io.dewey.server.database.tables.toUserRow
import io.dewey.server.repositories.AccessTokenRepository
import io.dewey.server.repositories.ServerSettingsRepository
import io.dewey.server.repositories.SessionRepository
import io.ktor.resources.href
import io.ktor.resources.serialization.ResourcesFormat
import io.ktor.server.application.Application
import io.ktor.server.application.install
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.koin.ktor.ext.inject
import kotlin.uuid.Uuid

private fun duplicateUsername(username: String) = "User with name $username already exists"

context(_: Transaction)
internal fun userRow(id: Uuid): UserRow? =
    UserTable
        .selectAll()
        .where { UserTable.id eq id }
        .firstOrNull()
        ?.toUserRow()

context(_: Transaction)
private fun setPermissions(
    userId: Uuid,
    permissions: UpdateUserPermissions,
) {
    val dbUser = userRow(userId)!!

    if (dbUser.admin && !permissions.isAdmin) requireAnotherAdminExists(userId)
    UserTable.update({ UserTable.id eq dbUser.id }) { it[admin] = permissions.isAdmin }
    LibraryUserTable.deleteWhere { LibraryUserTable.user eq userId }
    permissions.libraries.forEach { permission ->
        val libraryId =
            LibraryTable
                .select(LibraryTable.id)
                .where { LibraryTable.id eq permission.id }
                .singleOrNull()
                ?.get(LibraryTable.id) ?: throw ErrorResponse.notFound("Library", permission.id)
        // TODO We are not super consistent with how we handle inserts. Sometimes we
        //  require the [table]Row, someitmes we do this instead. But this is a probelm for
        //  tomorrows Niclas...
        LibraryUserTable.insert {
            it[user] = dbUser.id
            it[library] = libraryId
            it[LibraryUserTable.permissions] = permission.permissions
        }
    }
}

fun Application.configureAuthentication() {
    val deweyConfig by inject<DeweyConfig>()
    val accessTokens by inject<AccessTokenRepository>()
    val sessionRepository by inject<SessionRepository>()
    val serverSettings by inject<ServerSettingsRepository>()
    val keyPair = getOrCreateKeyPair(deweyConfig.jwtKeyFile)

    install(DeweyAuthenticationPlugin.build<UserPermissions, UpdateUserPermissions, AccessTokenPermissions>()) {
        ssl = deweyConfig.tls
        trustedProxies = deweyConfig.trustedProxies
        issuer = "dewey.io"
        sessionCookiePath = href(ResourcesFormat(), Api())
        keyPairs["dewey"] = keyPair
        activeKeyId = "dewey"

        for (guard in Guards.All) {
            configureGuard(
                guard,
                authHeader = if (guard in
                    Guards.CookieAllowed
                ) {
                    bearerFromHeaderOrCookie
                } else {
                    bearerFromHeader
                },
                refuseAccessTokens = guard in Guards.LoginOnly,
            ) { user, accessToken, setError ->
                val principal = DeweyPrincipalImpl(user.id, accessToken)
                if (guard !in Guards.AdminOnly || principal.permissions.isAdmin) return@configureGuard principal
                val reason =
                    if (principal.isAccessToken) "The access token has no admin rights" else "User is not an admin"
                setError(ErrorResponse.forbidden(reason))
                null
            }
        }

        sessions = sessionRepository

        getAccessToken { tokenId -> accessTokens.getTokenPermissions(tokenId) }

        getUserByUsername { username ->
            transaction {
                UserTable
                    .selectAll()
                    .where { UserTable.username eq username }
                    .firstOrNull()
                    ?.toUserRow()
                    ?.toExternalUser()
            }
        }

        allowNewSignups { serverSettings.get().allowNewSignups }

        getUserById { transaction { userRow(it)?.toExternalUser() } }

        isFirstUser { transaction { UserTable.selectAll().count() == 0L } }

        createUser { newUser, permissions ->
            transaction {
                rejectDuplicate(duplicateUsername(newUser.username)) {
                    val row =
                        UserRow(
                            id = Uuid.random(),
                            username = newUser.username,
                            passwordHash = newUser.passwordHash,
                            admin = newUser.admin,
                            tokenVersion = 0,
                        )
                    UserTable.insert(row)
                    if (permissions != null) setPermissions(row.id, permissions)
                    userRow(row.id)!!.toExternalUser()
                }
            }
        }

        listAllUsers { transaction { UserTable.selectAll().map { it.toUserRow().toExternalUser() } } }

        deleteUser {
            transaction {
                val dbUser = userRow(it.id) ?: return@transaction
                if (dbUser.admin) requireAnotherAdminExists(it.id)
                UserTable.deleteWhere { UserTable.id eq dbUser.id }
            }
        }

        renameUser { user, newName ->
            transaction {
                rejectDuplicate(duplicateUsername(newName)) {
                    UserTable.update({ UserTable.id eq user.id }) { it[username] = newName }
                    userRow(user.id)!!.toExternalUser()
                }
            }
        }

        updatePassword { user, update ->
            transaction {
                UserTable.update({ UserTable.id eq user.id }) {
                    it[passwordHash] = update.passwordHash
                    it[tokenVersion] = tokenVersion + 1
                }
                if (update.revokeAccessTokens) AccessTokenTable.deleteWhere { AccessTokenTable.user eq user.id }
                if (update.endSessions) {
                    val keptSession = update.keptSession
                    SessionTable.deleteWhere {
                        val ofUser = SessionTable.user eq user.id
                        if (keptSession == null) ofUser else ofUser and (SessionTable.id neq keptSession)
                    }
                }
                userRow(user.id)!!.toExternalUser()
            }
        }

        updateUserPermissions { currentUser, permissions ->
            transaction {
                setPermissions(currentUser.id, permissions)
                userRow(currentUser.id)!!.toExternalUser()
            }
        }

        getUserPermissions { user: DeweyDatabaseUser ->
            deweyPrincipalOrNull()?.takeIf { it.userId == user.id }?.permissions ?: resolveUserPermissions(user.id)
        }
    }
}
