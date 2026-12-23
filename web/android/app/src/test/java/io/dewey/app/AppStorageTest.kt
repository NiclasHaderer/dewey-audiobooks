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
    fun `reads whether progress is shown for the whole book`() {
        assertTrue(parseWholeBookProgress("""{"state":{"settings":{"wholeBookProgress":true}}}"""))
        assertFalse(parseWholeBookProgress("""{"state":{"settings":{"wholeBookProgress":false}}}"""))
        assertFalse(parseWholeBookProgress("""{"state":{"settings":null,"pending":null},"version":1}"""))
    }
}
