package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.server.DeweyTest
import io.dewey.server.live
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** A client decides when it sends the end of a body, so it can keep a request open until its rights are gone. */
class HeldBackRequestTest : DeweyTest() {
    private val asAdmin = """{"permissions":{"isAdmin":true,"libraries":[]}}"""
    private val asUser = """{"permissions":{"isAdmin":false,"libraries":[]}}"""

    private fun asMember(
        libraryId: Uuid,
        level: LibraryPermissionLevel,
    ) = """{"permissions":{"isAdmin":false,"libraries":[{"id":"$libraryId","permissions":"$level"}]}}"""

    @Test
    fun `a demoted admin cannot make itself admin again`() =
        live {
            register("admin")
            register("mallory")
            val admin = login("admin")!!
            val mallory = login("mallory")!!
            val path = "/api/auth/user/${id(mallory)}/permissions"
            assertEquals(200, send("PUT", path, asAdmin, admin).statusCode())

            val heldBack = park("PUT", path, asAdmin, mallory)
            assertEquals(200, send("PUT", path, asUser, admin).statusCode())

            assertContains(heldBack.finish(), "401")
            assertEquals(403, send("GET", "/api/auth/user", token = mallory).statusCode())
        }

    @Test
    fun `a stolen session is useless after the password change that revokes it`() =
        live {
            register("admin")
            register("mallory")
            val stolen = login("admin")!!
            val admin = login("admin")!!
            val mallory = login("mallory")!!

            val heldBack = park("PUT", "/api/auth/user/${id(mallory)}/permissions", asAdmin, stolen)
            val change = """{"currentPassword":"hunter22","newPassword":"correct horse"}"""
            assertEquals(204, send("POST", "/api/auth/user/${id(admin)}/password", change, admin).statusCode())

            assertContains(heldBack.finish(), "401")
            assertEquals(403, send("GET", "/api/auth/user", token = mallory).statusCode())
        }

    @Test
    fun `a demoted admin cannot reset another user's password`() =
        live {
            register("admin")
            register("mallory")
            val admin = login("admin")!!
            val mallory = login("mallory")!!
            val path = "/api/auth/user/${id(mallory)}/permissions"
            assertEquals(200, send("PUT", path, asAdmin, admin).statusCode())

            val reset = """{"currentPassword":"","newPassword":"owned by mallory"}"""
            val heldBack = park("POST", "/api/auth/user/${id(admin)}/password", reset, mallory)
            assertEquals(200, send("PUT", path, asUser, admin).statusCode())

            assertContains(heldBack.finish(), "403")
            assertNull(login("admin", "owned by mallory"))
        }

    @Test
    fun `a member who may only read by now cannot finish a write`() =
        live {
            val library = newLibrary("lib")
            val book = newBook("Dune", library)
            register("admin")
            register("member")
            val admin = login("admin")!!
            val member = login("member")!!
            val permissions = "/api/auth/user/${id(member)}/permissions"
            send("PUT", permissions, asMember(library, LibraryPermissionLevel.READ_WRITE), admin)

            val bookPath = "/api/libraries/$library/books/$book"
            val heldBack = park("PATCH", bookPath, """{"title":"Defaced"}""", member)
            send("PUT", permissions, asMember(library, LibraryPermissionLevel.READONLY), admin)

            assertContains(heldBack.finish(), "403")
            assertContains(send("GET", bookPath, token = admin).body(), "Dune")
        }
}
