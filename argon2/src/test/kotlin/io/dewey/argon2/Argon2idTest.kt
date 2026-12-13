package io.dewey.argon2

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The known answers are the reference implementation's own, from argon2/native/argon2/src/test.c
class Argon2idTest {
    @Test
    fun `hashes to the reference known answer`() {
        val hash = Argon2id.hash("password", "somesalt".encodeToByteArray(), 2, 256, 1, 32)
        assertEquals("\$argon2id\$v=19\$m=256,t=2,p=1\$c29tZXNhbHQ\$nf65EOgLrQMR/uIPnA4rEsF5h7TKyQwu9U1bMCHGi/4", hash)
    }

    @Test
    fun `verifies the right password only`() {
        val hash = "\$argon2id\$v=19\$m=256,t=2,p=1\$c29tZXNhbHQ\$nf65EOgLrQMR/uIPnA4rEsF5h7TKyQwu9U1bMCHGi/4"
        assertTrue(Argon2id.verify(hash, "password"))
        assertFalse(Argon2id.verify(hash, "differentpassword"))
    }

    @Test
    fun `verifies a hash with several lanes`() {
        val hash = "\$argon2id\$v=19\$m=256,t=2,p=2\$c29tZXNhbHQ\$bQk8UB/VmZZF4Oo79iDXuL5/0ttZwg2f/5U52iv1cDc"
        assertTrue(Argon2id.verify(hash, "password"))
    }

    @Test
    fun `rejects a malformed hash instead of reporting a mismatch`() {
        assertFailsWith<IllegalArgumentException> { Argon2id.verify("\$argon2id\$garbage", "password") }
    }
}
