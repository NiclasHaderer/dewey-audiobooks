package io.dewey.server.api

import io.dewey.client.models.DeweyCreateUser
import io.dewey.client.models.DeweyRegisterUser
import io.dewey.client.models.DeweyRegistration
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.UpdateLibraryPermissions
import io.dewey.client.models.UpdateUserPermissions
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.config.DeweyConfig
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.newLibrary
import io.dewey.server.plugins
import io.dewey.server.routing
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ClosedRegistrationTest : DeweyTest() {
    override fun configure(dataDir: Path) = DeweyConfig(dataDir = dataDir)

    private fun account(
        username: String,
        password: String = TEST_PASSWORD,
        isAdmin: Boolean = false,
        libraries: List<UpdateLibraryPermissions> = emptyList(),
        currentPassword: String = TEST_PASSWORD,
    ) = DeweyCreateUser(
        currentPassword = currentPassword,
        username = username,
        password = password,
        permissions = UpdateUserPermissions(isAdmin = isAdmin, libraries = libraries),
    )

    @Test
    fun `only the first of several people can register`() =
        testApplication {
            application {
                plugins()
                routing()
            }
            assertEquals(DeweyRegistration(firstUser = true, open = true), api.getRegistration().body())

            val answers =
                coroutineScope {
                    List(4) {
                        val user = DeweyRegisterUser(username = "user$it", password = TEST_PASSWORD)
                        async { api.registerUser(user).status }
                    }.awaitAll()
                }

            assertEquals(1, answers.count { it == HttpStatusCode.Created }, "answers: $answers")
            assertEquals(3, answers.count { it == HttpStatusCode.BadRequest }, "answers: $answers")
            assertEquals(DeweyRegistration(firstUser = false, open = false), api.getRegistration().body())
        }

    @Test
    fun `an admin creates users who can log in with the given access`() =
        deweyServer {
            val library = newLibrary("lib", folders = listOf("/media/books"))
            val admin = bearer(login("admin"))
            val access = listOf(UpdateLibraryPermissions(library, LibraryPermissionLevel.READONLY))

            assertEquals(HttpStatusCode.Created, api.createUser(account("reader", libraries = access), admin).status)
            assertEquals(HttpStatusCode.Created, api.createUser(account("second", isAdmin = true), admin).status)

            val reader = api.getCurrentUser(bearer(login("reader"))).body()
            assertFalse(reader.permissions.isAdmin)
            assertEquals(listOf(library), reader.permissions.libraries.map { it.id })
            assertTrue(
                api
                    .getCurrentUser(bearer(login("second")))
                    .body()
                    .permissions.isAdmin,
            )
        }

    @Test
    fun `other users cannot create accounts`() =
        deweyServer {
            api.createUser(account("reader"), bearer(login("admin")))

            val refused = api.createUser(account("friend"), bearer(login("reader")))

            assertEquals(HttpStatusCode.Forbidden, refused.status)
        }

    @Test
    fun `an account that is refused is not created`() =
        deweyServer {
            val admin = bearer(login("admin"))
            val unknownLibrary = listOf(UpdateLibraryPermissions(Uuid.random(), LibraryPermissionLevel.READONLY))

            assertEquals(HttpStatusCode.Conflict, api.createUser(account("admin"), admin).status)
            assertEquals(
                HttpStatusCode.BadRequest,
                api.createUser(account("reader", currentPassword = "not mine"), admin).status,
            )
            assertEquals(HttpStatusCode.BadRequest, api.createUser(account("reader", password = "short"), admin).status)
            assertEquals(
                HttpStatusCode.NotFound,
                api.createUser(account("reader", libraries = unknownLibrary), admin).status,
            )

            assertEquals(listOf("admin"), api.listUsers(admin).body().map { it.username })
        }
}
