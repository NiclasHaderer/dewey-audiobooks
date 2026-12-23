package io.dewey.server.api

import io.dewey.auth.interactions.SESSION_COOKIE
import io.dewey.client.models.AccessTokenPermissions
import io.dewey.client.models.CreateAccessToken
import io.dewey.client.models.DeweyChangePassword
import io.dewey.client.models.DeweyLoginUser
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.cookie
import io.dewey.server.database.sqliteUrl
import io.dewey.server.database.tables.SessionTable
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.dewey.server.repositories.SESSION_LIFETIME
import io.dewey.server.userId
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.sql.DriverManager
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class SessionTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.loginOn(device: String): String =
        api
            .loginUser(
                DeweyLoginUser(password = TEST_PASSWORD, username = "admin"),
                Headers.build { append(HttpHeaders.UserAgent, device) },
            ).body()
            .accessToken

    private suspend fun ApplicationTestBuilder.statusOf(token: String) = api.listLibraries(bearer(token)).status

    private fun lastUsed(ago: Duration) =
        transaction { SessionTable.update { it[lastUsedAt] = Clock.System.now() - ago } }

    @Test
    fun `logging out ends the session for everyone who has a copy of its token, and no other session`() =
        deweyServer {
            for (sent in listOf<(String) -> Headers>({ bearer(it) }, { cookie(SESSION_COOKIE, it) })) {
                val left = login("admin")
                val other = login("admin")

                assertEquals(HttpStatusCode.NoContent, api.logoutUser(sent(left)).status)

                assertEquals(HttpStatusCode.Unauthorized, statusOf(left))
                assertEquals(HttpStatusCode.OK, statusOf(other))
            }
        }

    @Test
    fun `deleted user is rejected with the same token`() =
        deweyServer {
            register("bob")
            val token = login("bob")
            val admin = login("admin")
            assertEquals(HttpStatusCode.OK, api.listLibraries(bearer(token)).status)

            assertEquals(HttpStatusCode.NoContent, api.deleteUser(userId("bob"), bearer(admin)).status)
            assertEquals(HttpStatusCode.Unauthorized, api.listLibraries(bearer(token)).status)
        }

    @Test
    fun `logging out without a usable token still succeeds`() =
        deweyServer {
            assertEquals(HttpStatusCode.NoContent, api.logoutUser().status)
            assertEquals(HttpStatusCode.NoContent, api.logoutUser(bearer("garbage")).status)
        }

    @Test
    fun `a session ends once it was not used for its lifetime, and using it starts that over`() =
        deweyServer {
            val token = login("admin")

            lastUsed(SESSION_LIFETIME - 1.hours)
            assertEquals(HttpStatusCode.OK, statusOf(token))
            assertTrue(
                api
                    .listSessions(bearer(token))
                    .body()
                    .single()
                    .lastUsedAt > Clock.System.now() - 1.hours,
            )

            lastUsed(SESSION_LIFETIME)
            assertEquals(HttpStatusCode.Unauthorized, statusOf(token))
        }

    @Test
    fun `a login clears away the sessions that have ended`() =
        deweyServer {
            login("admin")
            lastUsed(SESSION_LIFETIME)

            login("admin")

            assertEquals(1, transaction { SessionTable.selectAll().count() })
        }

    @Test
    fun `changing the password keeps the session that did it and ends the user's others`() =
        deweyServer {
            register("alice")
            val here = login("alice")
            val elsewhere = login("alice")
            val admin = login("admin")

            val change = DeweyChangePassword(currentPassword = TEST_PASSWORD, newPassword = TEST_PASSWORD)
            assertEquals(HttpStatusCode.NoContent, api.updatePassword(userId("alice"), change, bearer(here)).status)

            assertEquals(HttpStatusCode.OK, statusOf(here))
            assertEquals(HttpStatusCode.Unauthorized, statusOf(elsewhere))
            assertEquals(HttpStatusCode.OK, statusOf(admin))

            assertEquals(HttpStatusCode.NoContent, api.updatePassword(userId("alice"), change, bearer(admin)).status)

            assertEquals(HttpStatusCode.Unauthorized, statusOf(here))
            assertEquals(HttpStatusCode.OK, statusOf(admin))
        }

    @Test
    fun `only one of two password changes that arrive together wins`() =
        deweyServer {
            val sessions = List(2) { login("admin") }
            val id = userId("admin")

            val statuses =
                coroutineScope {
                    sessions
                        .mapIndexed { index, session ->
                            val change =
                                DeweyChangePassword(
                                    currentPassword = TEST_PASSWORD,
                                    newPassword = "new password $index",
                                )
                            async { api.updatePassword(id, change, bearer(session)).status }
                        }.awaitAll()
                }

            assertEquals(1, statuses.count { it == HttpStatusCode.NoContent }, "$statuses")
        }

    @Test
    fun `a user sees their own sessions and ends one from another device`() =
        deweyServer {
            register("alice")
            val alice = bearer(login("alice"))
            val phone = loginOn("Phone")
            val laptop = loginOn("Laptop")
            val sessions = api.listSessions(bearer(laptop)).body()
            val phoneId = sessions.single { it.userAgent == "Phone" }.id

            assertEquals(setOf("Phone", "Laptop"), sessions.map { it.userAgent }.toSet())
            assertEquals(1, api.listSessions(alice).body().size)
            assertEquals(HttpStatusCode.NotFound, api.endSession(phoneId, alice).status)
            assertEquals(HttpStatusCode.OK, statusOf(phone))

            assertEquals(HttpStatusCode.NoContent, api.endSession(phoneId, bearer(laptop)).status)

            assertEquals(HttpStatusCode.Unauthorized, statusOf(phone))
            assertEquals(HttpStatusCode.OK, statusOf(laptop))
        }

    @Test
    fun `an access token neither lists nor ends sessions`() =
        deweyServer {
            val session = bearer(login("admin"))
            val id = api
                .listSessions(session)
                .body()
                .single()
                .id
            val create =
                CreateAccessToken(
                    name = "cli",
                    permissions = AccessTokenPermissions(isAdmin = true, libraries = null),
                    password = TEST_PASSWORD,
                )
            val token = bearer(api.createAccessToken(create, session).body().token)

            assertEquals(HttpStatusCode.Forbidden, api.listSessions(token).status)
            assertEquals(HttpStatusCode.Forbidden, api.endSession(id, token).status)
        }

    @Test
    fun `using a session is recorded, also by requests that arrive together`() =
        deweyServer {
            val session = login("admin")
            val longAgo = Clock.System.now() - 1.days
            transaction { SessionTable.update { it[lastUsedAt] = longAgo } }

            val statuses =
                coroutineScope { List(20) { async { api.listLibraries(bearer(session)).status } }.awaitAll() }

            assertEquals(setOf(HttpStatusCode.OK), statuses.toSet())
            assertTrue(
                api
                    .listSessions(bearer(session))
                    .body()
                    .single()
                    .lastUsedAt > longAgo + 1.hours,
            )
        }

    @Test
    fun `a session is used while a library import keeps writing`() =
        deweyServer {
            val session = login("admin")
            var writing = true
            val writer =
                thread {
                    DriverManager.getConnection(sqliteUrl(config.sqliteFile)).use { connection ->
                        connection.createStatement().use { statement ->
                            while (writing) {
                                statement.execute("BEGIN IMMEDIATE")
                                statement.execute("UPDATE user SET admin = admin")
                                Thread.sleep(20)
                                statement.execute("COMMIT")
                                Thread.sleep(20)
                            }
                        }
                    }
                }
            try {
                val statuses =
                    List(40) {
                        lastUsed(1.days)
                        statusOf(session)
                    }

                assertEquals(setOf(HttpStatusCode.OK), statuses.toSet())
            } finally {
                writing = false
                writer.join()
            }
        }
}
