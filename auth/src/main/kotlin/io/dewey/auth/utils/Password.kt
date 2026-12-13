package io.dewey.auth.utils

import io.dewey.argon2.Argon2id
import io.dewey.auth.models.DeweyDatabaseUser
import java.security.SecureRandom

private val random = SecureRandom()

internal fun passwordMatches(
    password: String,
    user: DeweyDatabaseUser,
): Boolean = Argon2id.verify(user.passwordHash, password)

internal fun hashPassword(password: String): String {
    val salt = ByteArray(16).also(random::nextBytes)
    return Argon2id.hash(password, salt, iterations = 2, memoryKiB = 16384, parallelism = 1, hashLength = 32)
}
