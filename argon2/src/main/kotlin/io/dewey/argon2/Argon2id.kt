package io.dewey.argon2

import io.dewey.argon2.ffi.Argon2C
import io.dewey.nativeloader.NativeLoader
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE

private val argon2Loaded by lazy { NativeLoader.load("argon2") }

/** Argon2id through the reference implementation, with hashes in the PHC string format (`$argon2id$v=19$m=...`). */
object Argon2id {
    fun hash(
        password: String,
        salt: ByteArray,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
        hashLength: Int,
    ): String {
        argon2Loaded
        Arena.ofConfined().use { arena ->
            val passwordBytes = password.encodeToByteArray()
            val length =
                Argon2C.argon2_encodedlen(
                    iterations,
                    memoryKiB,
                    parallelism,
                    salt.size,
                    hashLength,
                    Argon2C.Argon2_id(),
                )
            val encoded = arena.allocate(length)
            val result =
                Argon2C.argon2id_hash_encoded(
                    iterations,
                    memoryKiB,
                    parallelism,
                    arena.allocateFrom(JAVA_BYTE, *passwordBytes),
                    passwordBytes.size.toLong(),
                    arena.allocateFrom(JAVA_BYTE, *salt),
                    salt.size.toLong(),
                    hashLength.toLong(),
                    encoded,
                    length,
                )
            check(result == Argon2C.ARGON2_OK()) { "Argon2 hashing failed with error code $result" }
            return encoded.getString(0)
        }
    }

    /** Takes its parameters from [encoded], so hashes made with other settings keep verifying. */
    fun verify(
        encoded: String,
        password: String,
    ): Boolean {
        argon2Loaded
        Arena.ofConfined().use { arena ->
            val passwordBytes = password.encodeToByteArray()
            val result =
                Argon2C.argon2_verify(
                    arena.allocateFrom(encoded),
                    arena.allocateFrom(JAVA_BYTE, *passwordBytes),
                    passwordBytes.size.toLong(),
                    Argon2C.Argon2_id(),
                )
            return result == Argon2C.ARGON2_OK()
        }
    }
}
