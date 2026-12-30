package io.dewey.server.api

import io.dewey.client.models.DeweyChangePassword
import io.dewey.client.models.DeweyCreateUser
import io.dewey.client.models.DeweyLoginUser
import io.dewey.client.models.DeweyModifyPermissions
import io.dewey.client.models.DeweyRegisterUser
import io.dewey.client.models.DeweyRegistration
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
    fun `registration stays open when new signups are allowed`() =
        deweyServer {
            assertEquals(DeweyRegistration(firstUser = false, open = true), api.getRegistration().body())
        }

    @Test
    fun `a taken username can neither be registered nor renamed to`() =
        deweyServer {
            register("listener")

            val registered = api.registerUser(DeweyRegisterUser(password = TEST_PASSWORD, username = "admin"))
            assertEquals(HttpStatusCode.Conflict, registered.status)

            val renamed =
                api.updateUsername(userId("listener"), DeweyRenameUser(TEST_PASSWORD, "admin"), bearer(login("admin")))
            assertEquals(HttpStatusCode.Conflict, renamed.status)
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
            val renamed = api.updateUsername(userId(longest), DeweyRenameUser(TEST_PASSWORD, tooLong), session)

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
                        val change = DeweyChangePassword(TEST_PASSWORD, "new password $it")
                        async { api.updatePassword(adminId, change, session).status }
                    }.awaitAll()
                }

            assertEquals(1, answers.count { it == HttpStatusCode.NoContent }, "answers: $answers")
        }

    @Test
    fun `nothing about an account changes without the password of whoever changes it`() =
        deweyServer {
            register("listener")
            val admin = bearer(login("admin"))
            val listener = userId("listener")
            val permissions = UpdateUserPermissions(isAdmin = true, libraries = emptyList())

            val answers =
                listOf(
                    api.updateUsername(listener, DeweyRenameUser("wrong", "renamed"), admin),
                    api.updatePermissions(listener, DeweyModifyPermissions("wrong", permissions), admin),
                    api.updatePassword(listener, DeweyChangePassword("wrong", "another password"), admin),
                    api.deleteUser(listener, PasswordConfirmation("wrong"), admin),
                ).map { it.status }

            assertEquals(List(4) { HttpStatusCode.BadRequest }, answers)
            val current = api.getCurrentUser(bearer(login("listener"))).body()
            assertEquals("listener", current.username)
            assertEquals(false, current.permissions.isAdmin)
        }

    @Test
    fun `an admin who knows the password is not stopped from changing many accounts`() =
        deweyServer {
            register("listener")
            val admin = bearer(login("admin"))
            val listener = userId("listener")

            val answers =
                List(15) { api.updateUsername(listener, DeweyRenameUser(TEST_PASSWORD, "user$it"), admin).status }

            assertEquals(List(15) { HttpStatusCode.OK }, answers)
        }

    @Test
    fun `an admin confirms with their own password, not with the one of the other user`() =
        deweyServer {
            val admin = bearer(login("admin"))
            val access = UpdateUserPermissions(isAdmin = false, libraries = emptyList())
            api.createUser(DeweyCreateUser(TEST_PASSWORD, "their password", access, "listener"), admin)
            val listener = userId("listener")

            suspend fun answersTo(password: String) =
                listOf(
                    api.updateUsername(listener, DeweyRenameUser(password, "renamed"), admin),
                    api.updatePermissions(listener, DeweyModifyPermissions(password, access), admin),
                    api.updatePassword(listener, DeweyChangePassword(password, "their password"), admin),
                    api.deleteUser(listener, PasswordConfirmation(password), admin),
                ).map { it.status }

            assertEquals(List(4) { HttpStatusCode.BadRequest }, answersTo("their password"))
            assertEquals(
                listOf(HttpStatusCode.OK, HttpStatusCode.OK, HttpStatusCode.NoContent, HttpStatusCode.NoContent),
                answersTo(TEST_PASSWORD),
            )
        }
}
