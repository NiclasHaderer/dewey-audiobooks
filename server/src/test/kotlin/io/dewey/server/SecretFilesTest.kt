package io.dewey.server

import io.dewey.server.plugins.auth.getOrCreateKeyPair
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import java.nio.file.attribute.PosixFilePermission.OWNER_READ
import java.nio.file.attribute.PosixFilePermission.OWNER_WRITE
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.exists
import kotlin.io.path.getPosixFilePermissions
import kotlin.io.path.name
import kotlin.io.path.setPosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals

@DisabledOnOs(OS.WINDOWS, disabledReason = "Windows has no POSIX permissions")
class SecretFilesTest : DeweyTest() {
    private val ownerOnly = setOf(OWNER_READ, OWNER_WRITE)

    @Test
    fun `only the owner can read the signing key`() {
        getOrCreateKeyPair(config.jwtKeyFile)
        assertEquals(ownerOnly, config.jwtKeyFile.getPosixFilePermissions())
    }

    @Test
    fun `a signing key others could read is closed off and stays the same key`() {
        val key = getOrCreateKeyPair(config.jwtKeyFile)
        config.jwtKeyFile.setPosixFilePermissions(PosixFilePermissions.fromString("rw-r--r--"))

        assertEquals(key.public, getOrCreateKeyPair(config.jwtKeyFile).public)
        assertEquals(ownerOnly, config.jwtKeyFile.getPosixFilePermissions())
    }

    @Test
    fun `only the owner can read the database with the password hashes`() {
        newLibrary("lib")
        val files = listOf("", "-wal", "-shm").map { config.sqliteFile.resolveSibling(config.sqliteFile.name + it) }
        for (file in files.filter { it.exists() }) {
            assertEquals(ownerOnly, file.getPosixFilePermissions(), file.name)
        }
    }
}
