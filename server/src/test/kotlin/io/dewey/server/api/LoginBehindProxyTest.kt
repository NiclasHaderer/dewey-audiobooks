package io.dewey.server.api

import io.dewey.client.models.DeweyLoginUser
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.config.DeweyConfig
import io.dewey.server.deweyServer
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class LoginBehindProxyTest : DeweyTest() {
    override fun configure(dataDir: Path) = DeweyConfig(dataDir = dataDir, trustedProxies = 2)

    private suspend fun ApplicationTestBuilder.tryLogin(
        password: String,
        vararg forwardedFor: String,
    ) = api
        .loginUser(
            DeweyLoginUser(password = password, username = "admin"),
            Headers.build { forwardedFor.forEach { append(HttpHeaders.XForwardedFor, it) } },
        ).status

    @Test
    fun `somebody guessing from another address does not keep the user from logging in`() =
        deweyServer {
            val guesses = List(30) { tryLogin("wrong-$it", "8.8.8.8, 10.0.0.1") }

            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
            assertEquals(HttpStatusCode.TooManyRequests, tryLogin(TEST_PASSWORD, "8.8.8.8, 10.0.0.1"))
            assertEquals(HttpStatusCode.OK, tryLogin(TEST_PASSWORD, "9.9.9.9, 10.0.0.1"))
        }

    @Test
    fun `addresses the client put in front of the real one are ignored`() =
        deweyServer {
            val inOneHeader = List(15) { tryLogin("wrong-$it", "1.1.1.$it, 8.8.8.8, 10.0.0.1") }
            val inTwoHeaders = List(15) { tryLogin("wrong-$it", "1.1.1.$it", "8.8.8.8, 10.0.0.1") }

            assertEquals(HttpStatusCode.TooManyRequests, inOneHeader.last())
            assertEquals(setOf(HttpStatusCode.TooManyRequests), inTwoHeaders.toSet())
        }

    @Test
    fun `the addresses of one IPv6 network count as one`() =
        deweyServer {
            val guesses = List(30) { tryLogin("wrong-$it", "2a01:4f8:1:2::$it, 10.0.0.1") }

            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
            assertEquals(HttpStatusCode.OK, tryLogin(TEST_PASSWORD, "2a01:4f8:1:3::1, 10.0.0.1"))
        }

    @Test
    fun `the port a proxy adds to an address does not count`() =
        deweyServer {
            val ipv4 = List(30) { tryLogin("wrong-$it", "8.8.8.8:${50_000 + it}, 10.0.0.1") }
            val ipv6 = List(30) { tryLogin("wrong-$it", "[2a01:4f8:1:2::1]:${50_000 + it}, 10.0.0.1") }

            assertEquals(HttpStatusCode.TooManyRequests, ipv4.last())
            assertEquals(HttpStatusCode.TooManyRequests, ipv6.last())
        }

    @Test
    fun `calls that did not pass every proxy count as one client`() =
        deweyServer {
            val guesses = List(30) { tryLogin("wrong-$it", "1.1.1.$it") }

            assertEquals(HttpStatusCode.TooManyRequests, guesses.last())
        }
}
