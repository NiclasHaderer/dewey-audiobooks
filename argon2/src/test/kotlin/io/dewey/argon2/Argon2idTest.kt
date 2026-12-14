package io.dewey.argon2

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The known answer is the reference implementation's own, from argon2/native/argon2/src/test.c
class Argon2idTest {
    @Test
    fun `hashes to the reference known answer and verifies only the right password`() {
        val hash = Argon2id.hash("password", "somesalt".encodeToByteArray(), 2, 256, 1, 32)
        assertEquals("\$argon2id\$v=19\$m=256,t=2,p=1\$c29tZXNhbHQ\$nf65EOgLrQMR/uIPnA4rEsF5h7TKyQwu9U1bMCHGi/4", hash)
        assertTrue(Argon2id.verify(hash, "password"))
        assertFalse(Argon2id.verify(hash, "differentpassword"))
    }
}
