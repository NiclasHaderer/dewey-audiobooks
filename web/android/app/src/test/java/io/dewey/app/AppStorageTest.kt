package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppStorageTest {
    @Test
    fun `reads the login the page stored`() {
        val login = parseLogin("""{"server":"https://dewey.test","userId":"u1","token":"t1"}""")!!

        assertEquals("https://dewey.test/", login.server.toString())
        assertEquals("t1", login.token)
    }

    @Test
    fun `there is no login before the first one and after a session has ended`() {
        assertNull(parseLogin("""{"server":""}"""))
        assertNull(parseLogin("""{"server":"https://dewey.test","userId":"u1"}"""))
    }

    @Test
    fun `reads the settings the player needs`() {
        val autoSleep = """{"enabled":true,"from":"22:00","to":"06:00","minutes":45}"""
        val stored = """{"wholeBookProgress":true,"autoSleep":$autoSleep}"""
        val settings = parseAppSettings("""{"state":{"settings":$stored},"version":1}""")!!

        assertTrue(settings.wholeBookProgress)
        assertEquals(45, settings.autoSleep?.minutes)
    }

    @Test
    fun `settings can be missing, or come from a server that does not have all of them`() {
        assertNull(parseAppSettings("""{"state":{"settings":null,"pending":null},"version":1}"""))

        val settings = parseAppSettings("""{"state":{"settings":{"continueListeningWeeks":8}}}""")!!
        assertFalse(settings.wholeBookProgress)
        assertNull(settings.autoSleep)
    }
}
