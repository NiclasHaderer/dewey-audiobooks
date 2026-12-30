package io.dewey.server.api

import io.dewey.client.models.DeweyChangePassword
import io.dewey.client.models.DeweyLoginUser
import io.dewey.client.models.DeweyRegisterUser
import io.dewey.client.models.DeweyRegistration
import io.dewey.client.models.DeweyRenameUser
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

            val renamed = api.updateUsername(userId("listener"), DeweyRenameUser("admin"), bearer(login("admin")))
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
                        val change = DeweyChangePassword(TEST_PASSWORD, "new password $it")
                        async { api.updatePassword(adminId, change, session).status }
                    }.awaitAll()
                }

            assertEquals(1, answers.count { it == HttpStatusCode.NoContent }, "answers: $answers")
        }
}
