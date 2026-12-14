package io.dewey.auth.utils

import io.dewey.argon2.Argon2id
import io.dewey.auth.models.DeweyDatabaseUser

internal fun passwordMatches(
    password: String,
    user: DeweyDatabaseUser,
): Boolean = Argon2id.verify(user.passwordHash, password)

internal fun hashPassword(password: String): String = Argon2id.hash(password)
