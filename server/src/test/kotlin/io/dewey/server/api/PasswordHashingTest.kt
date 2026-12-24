package io.dewey.server.api

import io.dewey.server.DeweyTest
import io.dewey.server.live
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class PasswordHashingTest : DeweyTest() {
    @Test
    fun `the old password authorizes only one of several concurrent changes`() =
        live {
            register("admin")
            val token = login("admin")!!
            val path = "/api/auth/user/${id(token)}/password"

            val answers =
                List(4) {
                    val body = """{"currentPassword":"hunter22","newPassword":"new password $it"}"""
                    sendAsync(request("POST", path, body, token))
                }.map { it.join().statusCode() }

            assertEquals(1, answers.count { it == 204 }, "answers: $answers")
            assertNotNull(login("admin", "new password ${answers.indexOf(204)}"))
        }

    @Test
    fun `a burst of registrations does not hold up other requests`() =
        live {
            register("admin")
            send("POST", "/api/ping")
            val taken = """{"username":"admin","password":"some password"}"""
            val burst = List(200) { sendAsync(request("POST", "/api/auth/register", taken)) }
            Thread.sleep(200)

            val ping = measureTime { assertEquals(204, send("POST", "/api/ping").statusCode()) }

            assertTrue(burst.any { !it.isDone }, "the burst was over before the ping, so this shows nothing")
            assertTrue(ping < 1.seconds, "the ping took $ping")
            burst.forEach { it.join() }
        }
}
