package io.dewey.server.api

import io.dewey.client.models.DeweyChangePassword
import io.dewey.client.models.DeweyLoginUser
import io.dewey.client.models.DeweyRenameUser
import io.dewey.client.models.PasswordConfirmation
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.dewey.server.userId
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime
import kotlin.uuid.Uuid

class LoginThrottleTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.tryLogin(
        username: String,
        password: String,
        forwardedFor: String? = null,
    ) = api
        .loginUser(
            DeweyLoginUser(password = password, username = username),
            Headers.build { forwardedFor?.let { append(HttpHeaders.XForwardedFor, it) } },
        ).status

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
    fun `renaming the user does not allow more guesses`() =
        deweyServer {
            val session = bearer(login("admin"))
            val adminId = userId("admin")
            repeat(30) {
                tryLogin("admin", "wrong-$it")
                api.revokeAccessToken(Uuid.random(), PasswordConfirmation("wrong-$it"), session)
            }

            assertEquals(HttpStatusCode.OK, api.updateUsername(adminId, DeweyRenameUser("renamed"), session).status)

            assertEquals(HttpStatusCode.TooManyRequests, tryLogin("renamed", "wrong"))
            assertEquals(
                HttpStatusCode.TooManyRequests,
                api.revokeAccessToken(Uuid.random(), PasswordConfirmation("wrong"), session).status,
            )
        }

    @Test
    fun `an unknown user takes as long to refuse as a wrong password`() =
        deweyServer {
            // In turns, so that a busy machine slows down both alike
            val times =
                List(8) {
                    measureTime { tryLogin("admin", "wrong") } to measureTime { tryLogin("nobody", "wrong") }
                }
            val wrongPassword = times.minOf { it.first }
            val unknownUser = times.minOf { it.second }
            assertTrue(unknownUser > wrongPassword / 2, "unknown user: $unknownUser, wrong password: $wrongPassword")
        }

    @Test
    fun `guessing at the login does not keep somebody logged in from changing the password`() =
        deweyServer {
            val session = bearer(login("admin"))
            val adminId = userId("admin")
            repeat(30) { tryLogin("admin", "wrong-$it") }

            val change = DeweyChangePassword(currentPassword = TEST_PASSWORD, newPassword = "another-password")

            assertEquals(HttpStatusCode.NoContent, api.updatePassword(adminId, change, session).status)
        }

    @Test
    fun `without a trusted proxy a client cannot make up another address`() =
        deweyServer {
            register("alice")
            val guesses = List(30) { tryLogin("alice", "wrong-$it", forwardedFor = "8.8.8.$it") }

            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
        }
}
