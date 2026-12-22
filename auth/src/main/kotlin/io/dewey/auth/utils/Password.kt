package io.dewey.auth.utils

import io.dewey.argon2.Argon2id
import io.dewey.auth.models.DeweyDatabaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Every hash takes 64 MiB and tens of milliseconds. Anyone may ask for one by logging in, so only a few run at a time,
// and none on the threads that answer the other requests.
private val hashing =
    Dispatchers.IO.limitedParallelism((Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1))

internal suspend fun passwordMatches(
    password: String,
    user: DeweyDatabaseUser,
): Boolean = withContext(hashing) { Argon2id.verify(user.passwordHash, password) }

internal suspend fun hashPassword(password: String): String = withContext(hashing) { Argon2id.hash(password) }
