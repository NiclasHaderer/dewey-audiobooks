package io.dewey.server.plugins.auth

import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeyPairTest {
    @Test
    fun `a generated key file loads back as the same key`() {
        val file = createTempDirectory("dewey-key").resolve("jwt.pem")
        try {
            val created = getOrCreateKeyPair(file)
            assertTrue(file.readText().startsWith("-----BEGIN RSA PRIVATE KEY-----\n"))

            val loaded = getOrCreateKeyPair(file)
            assertEquals(created.private, loaded.private)
            assertEquals(created.public, loaded.public)
        } finally {
            file.parent.toFile().deleteRecursively()
        }
    }
}
