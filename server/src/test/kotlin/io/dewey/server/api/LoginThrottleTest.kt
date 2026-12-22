package io.dewey.server.api

import io.dewey.client.models.DeweyLoginUser
import io.dewey.client.models.PasswordConfirmation
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.measureTime
import kotlin.uuid.Uuid

class LoginThrottleTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.tryLogin(
        username: String,
        password: String,
    ) = api.loginUser(DeweyLoginUser(password = password, username = username)).status

    @Test
    fun `guessing a password is stopped, for that user only`() =
        deweyServer {
            register("alice")
            val guesses = List(30) { tryLogin("alice", "wrong-$it") }

            assertEquals(HttpStatusCode.BadRequest, guesses.first())
            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
            assertEquals(HttpStatusCode.TooManyRequests, tryLogin("alice", TEST_PASSWORD))
            assertEquals(HttpStatusCode.OK, tryLogin("admin", TEST_PASSWORD))
        }

    @Test
    fun `a user that does not exist is throttled the same way`() =
        deweyServer {
            assertEquals(HttpStatusCode.TooManyRequests, List(30) { tryLogin("nobody", "wrong-$it") }.last())
        }

    @Test
    fun `logging in clears the failed attempts`() =
        deweyServer {
            repeat(4) {
                repeat(5) { tryLogin("admin", "wrong") }
                assertEquals(HttpStatusCode.OK, tryLogin("admin", TEST_PASSWORD))
            }
        }

    @Test
    fun `a stolen session cannot guess the password through the access tokens`() =
        deweyServer {
            val session = bearer(login("admin"))
            val guesses =
                List(30) { api.revokeAccessToken(Uuid.random(), PasswordConfirmation("wrong-$it"), session).status }
            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
        }

    @Test
    fun `an unknown user takes as long to refuse as a wrong password`() =
        deweyServer {
            suspend fun fastest(username: String): Duration =
                List(5) { measureTime { tryLogin(username, "wrong") } }.min()
            val wrongPassword = fastest("admin")
            val unknownUser = fastest("nobody")
            assertTrue(unknownUser > wrongPassword / 2, "unknown user: $unknownUser, wrong password: $wrongPassword")
        }
}
