package io.dewey.server.repositories

import io.dewey.auth.DeweySessions
import io.dewey.models.LoginSession
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.database.tables.SessionTable
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

private const val MAX_USER_AGENT_LENGTH = 500

// Using a session keeps it alive, so only a device that was left alone for this long has to log in again
internal val SESSION_LIFETIME = 30.days

interface SessionRepository : DeweySessions {
    fun list(userId: Uuid): List<LoginSession>

    fun end(
        userId: Uuid,
        sessionId: Uuid,
    )
}

class SessionRepositoryImpl : SessionRepository {
    override fun start(
        userId: Uuid,
        userAgent: String?,
    ): Uuid {
        val now = Clock.System.now()
        return transaction {
            SessionTable.deleteWhere { lastUsedAt lessEq now - SESSION_LIFETIME }
            SessionTable
                .insertAndGetId {
                    it[user] = userId
                    it[SessionTable.userAgent] = userAgent?.take(MAX_USER_AGENT_LENGTH)
                    it[createdAt] = now
                    it[lastUsedAt] = now
                }.value
        }
    }

    override fun recordUse(sessionId: Uuid): Boolean {
        val lastUsedAt =
            transaction {
                SessionTable
                    .select(SessionTable.lastUsedAt)
                    .where { SessionTable.id eq sessionId }
                    .singleOrNull()
                    ?.get(SessionTable.lastUsedAt)
            } ?: return false
        val now = Clock.System.now()
        val unusedFor = now - lastUsedAt
        if (unusedFor >= SESSION_LIFETIME) return false
        if (unusedFor >= LAST_USED_RESOLUTION) {
            // In its own transaction, because SQLite refuses one that turns from reading to writing after another has written
            transaction { SessionTable.update({ SessionTable.id eq sessionId }) { it[SessionTable.lastUsedAt] = now } }
        }
        return true
    }

    override fun end(sessionId: Uuid) {
        transaction { SessionTable.deleteWhere { SessionTable.id eq sessionId } }
    }

    override fun list(userId: Uuid): List<LoginSession> =
        transaction {
            SessionTable
                .selectAll()
                .where {
                    (SessionTable.user eq userId) and
                        (SessionTable.lastUsedAt greater Clock.System.now() - SESSION_LIFETIME)
                }.orderBy(SessionTable.lastUsedAt to SortOrder.DESC)
                .map {
                    LoginSession(
                        id = it[SessionTable.id].value,
                        userAgent = it[SessionTable.userAgent],
                        createdAt = it[SessionTable.createdAt],
                        lastUsedAt = it[SessionTable.lastUsedAt],
                    )
                }
        }

    override fun end(
        userId: Uuid,
        sessionId: Uuid,
    ) {
        val ended =
            transaction { SessionTable.deleteWhere { (SessionTable.id eq sessionId) and (user eq userId) } }
        if (ended == 0) throw ErrorResponse.notFound("Session", sessionId)
    }
}
