package io.dewey.server.api

import io.dewey.client.models.DeweyChangePassword
import io.dewey.client.models.DeweyCreateUser
import io.dewey.client.models.DeweyLoginUser
import io.dewey.client.models.DeweyModifyPermissions
import io.dewey.client.models.DeweyRegisterUser
import io.dewey.client.models.DeweyRenameUser
import io.dewey.client.models.PasswordConfirmation
import io.dewey.client.models.UpdateUserPermissions
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.dewey.server.userId
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.test.Test
import kotlin.test.assertEquals

class AuthTest : DeweyTest() {
    @Test
    fun `a taken username can neither be registered nor renamed to`() =
        deweyServer {
            register("listener")

            val registered = api.registerUser(DeweyRegisterUser(password = TEST_PASSWORD, username = "admin"))
            assertEquals(HttpStatusCode.Conflict, registered.status)

            val renamed = api.updateUsername(userId("listener"), DeweyRenameUser("admin"), bearer(login("admin")))
            assertEquals(HttpStatusCode.Conflict, renamed.status)
        }

    @Test
    fun `users can rename themselves but nobody else`() =
        deweyServer {
            register("listener")
            val listener = bearer(login("listener"))

            val other = api.updateUsername(userId("admin"), DeweyRenameUser("renamed"), listener)
            val own = api.updateUsername(userId("listener"), DeweyRenameUser("renamed"), listener)

            assertEquals(HttpStatusCode.Forbidden, other.status)
            assertEquals(HttpStatusCode.OK, own.status)
        }

    @Test
    fun `a username is at most as long as the database keeps`() =
        deweyServer {
            val longest = "a".repeat(255)
            val tooLong = "a".repeat(256)
            register(longest)
            val session = bearer(login(longest))

            val registered = api.registerUser(DeweyRegisterUser(password = TEST_PASSWORD, username = tooLong))
            val loggedIn = api.loginUser(DeweyLoginUser(password = TEST_PASSWORD, username = tooLong))
            val renamed = api.updateUsername(userId(longest), DeweyRenameUser(tooLong), session)

            assertEquals(HttpStatusCode.BadRequest, registered.status)
            assertEquals(HttpStatusCode.BadRequest, loggedIn.status)
            assertEquals(HttpStatusCode.BadRequest, renamed.status)
        }

    @Test
    fun `the old password authorizes only one of several concurrent changes`() =
        deweyServer {
            val session = bearer(login("admin"))
            val adminId = userId("admin")

            val answers =
                coroutineScope {
                    List(4) {
                        val change =
                            DeweyChangePassword(
                                ownPassword = TEST_PASSWORD,
                                newPassword = "new password $it",
                                logoutOtherDevices = false,
                                revokeAccessTokens = false,
                            )
                        async { api.updatePassword(adminId, change, session).status }
                    }.awaitAll()
                }

            assertEquals(1, answers.count { it == HttpStatusCode.NoContent }, "answers: $answers")
        }

    @Test
    fun `an admin who knows the password is not stopped from changing many accounts`() =
        deweyServer {
            register("listener")
            val admin = bearer(login("admin"))
            val listener = userId("listener")
            val access = UpdateUserPermissions(isAdmin = false, libraries = emptyList())

            val answers =
                List(15) {
                    api.updatePermissions(listener, DeweyModifyPermissions(TEST_PASSWORD, access), admin).status
                }

            assertEquals(List(15) { HttpStatusCode.OK }, answers)
        }

    @Test
    fun `an admin confirms with their own password, not with the one of the other user`() =
        deweyServer {
            val admin = bearer(login("admin"))
            val access = UpdateUserPermissions(isAdmin = false, libraries = emptyList())
            api.createUser(DeweyCreateUser(TEST_PASSWORD, "their password", access, "listener"), admin)
            val listener = userId("listener")
            val passwordChange =
                DeweyChangePassword(
                    ownPassword = "their password",
                    newPassword = "their password",
                    logoutOtherDevices = false,
                    revokeAccessTokens = false,
                )

            suspend fun answersTo(password: String) =
                listOf(
                    api.updatePermissions(listener, DeweyModifyPermissions(password, access), admin),
                    api.updatePassword(listener, passwordChange.copy(ownPassword = password), admin),
                    api.deleteUser(listener, PasswordConfirmation(password), admin),
                ).map { it.status }

            assertEquals(List(3) { HttpStatusCode.BadRequest }, answersTo("their password"))
            assertEquals(
                listOf(HttpStatusCode.OK, HttpStatusCode.NoContent, HttpStatusCode.NoContent),
                answersTo(TEST_PASSWORD),
            )
        }
}
