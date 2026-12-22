package io.dewey.server.repositories

import io.dewey.models.AccessToken
import io.dewey.models.AccessTokenPermissions
import io.dewey.models.CreateAccessToken
import io.dewey.models.UpdateAccessToken
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.database.extensions.rejectDuplicate
import io.dewey.server.database.tables.AccessTokenTable
import io.dewey.server.events.recordPermissionChange
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

interface AccessTokenRepository {
    fun create(
        userId: Uuid,
        create: CreateAccessToken,
    ): AccessToken

    fun list(userId: Uuid): List<AccessToken>

    fun get(
        userId: Uuid,
        tokenId: Uuid,
    ): AccessToken

    fun update(
        userId: Uuid,
        tokenId: Uuid,
        update: UpdateAccessToken,
    ): AccessToken

    fun revoke(
        userId: Uuid,
        tokenId: Uuid,
    )

    fun getTokenPermissions(tokenId: Uuid): AccessTokenPermissions?
}

internal val LAST_USED_RESOLUTION = 1.minutes

private fun duplicateName(name: String) = "You already have an access token named $name"

class AccessTokenRepositoryImpl : AccessTokenRepository {
    override fun create(
        userId: Uuid,
        create: CreateAccessToken,
    ): AccessToken {
        val now = Clock.System.now()
        val tokenName = create.name.trim()
        return transaction {
            val id =
                rejectDuplicate(duplicateName(tokenName)) {
                    AccessTokenTable.insertAndGetId {
                        it[user] = userId
                        it[name] = tokenName
                        it[permissions] = create.permissions
                        it[createdAt] = now
                        it[expiresAt] = create.expiresAt
                    }
                }
            AccessTokenTable
                .selectAll()
                .where { AccessTokenTable.id eq id }
                .single()
                .toAccessToken()
        }
    }

    override fun list(userId: Uuid): List<AccessToken> =
        transaction {
            AccessTokenTable
                .selectAll()
                .where { AccessTokenTable.user eq userId }
                .orderBy(AccessTokenTable.createdAt to SortOrder.ASC)
                .map { it.toAccessToken() }
        }

    override fun get(
        userId: Uuid,
        tokenId: Uuid,
    ): AccessToken =
        transaction {
            AccessTokenTable
                .selectAll()
                .where { (AccessTokenTable.id eq tokenId) and (AccessTokenTable.user eq userId) }
                .singleOrNull()
                ?.toAccessToken() ?: throw ErrorResponse.notFound("Access token", tokenId)
        }

    override fun update(
        userId: Uuid,
        tokenId: Uuid,
        update: UpdateAccessToken,
    ): AccessToken =
        transaction {
            val tokenName = update.name.trim()
            val updated =
                rejectDuplicate(duplicateName(tokenName)) {
                    AccessTokenTable.update(
                        { (AccessTokenTable.id eq tokenId) and (AccessTokenTable.user eq userId) },
                    ) {
                        it[name] = tokenName
                        it[permissions] = update.permissions
                    }
                }
            if (updated == 0) throw ErrorResponse.notFound("Access token", tokenId)
            recordPermissionChange()
            get(userId, tokenId)
        }

    override fun revoke(
        userId: Uuid,
        tokenId: Uuid,
    ) {
        val deleted =
            transaction {
                AccessTokenTable.deleteWhere { (AccessTokenTable.id eq tokenId) and (user eq userId) }
            }
        if (deleted == 0) throw ErrorResponse.notFound("Access token", tokenId)
    }

    override fun getTokenPermissions(tokenId: Uuid): AccessTokenPermissions? =
        transaction {
            val row =
                AccessTokenTable
                    .select(AccessTokenTable.lastUsedAt, AccessTokenTable.permissions)
                    .where { AccessTokenTable.id eq tokenId }
                    .singleOrNull() ?: return@transaction null
            val lastUsedAt = row[AccessTokenTable.lastUsedAt]
            val now = Clock.System.now()
            if (lastUsedAt == null || now - lastUsedAt >= LAST_USED_RESOLUTION) {
                AccessTokenTable.update({ AccessTokenTable.id eq tokenId }) { it[this.lastUsedAt] = now }
            }
            row[AccessTokenTable.permissions]
        }
}

private fun ResultRow.toAccessToken() =
    AccessToken(
        id = this[AccessTokenTable.id].value,
        name = this[AccessTokenTable.name],
        createdAt = this[AccessTokenTable.createdAt],
        lastUsedAt = this[AccessTokenTable.lastUsedAt],
        expiresAt = this[AccessTokenTable.expiresAt],
        permissions = this[AccessTokenTable.permissions],
    )
