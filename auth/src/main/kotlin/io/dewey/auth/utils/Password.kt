package io.dewey.auth.utils

import io.dewey.argon2.Argon2id
import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.models.DeweyDatabaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Every hash takes 64 MiB, and anyone can ask for one by trying to log in
private val hashing =
    Dispatchers.IO.limitedParallelism((Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1))

private val hashOfNobody by lazy { Argon2id.hash("") }

internal suspend fun DeweyAuthConfig<*, *, *>.passwordMatches(
    password: String,
    user: DeweyDatabaseUser,
): Boolean = confirmationThrottle.userWithPassword(PasswordThrottle.Key(user.id.toString()), user, password) != null

internal suspend fun DeweyAuthConfig<*, *, *>.userForLogin(
    username: String,
    password: String,
    network: String,
): DeweyDatabaseUser? {
    val user = getUserByUsername(username)
    val key = PasswordThrottle.Key(user?.id?.toString() ?: username, network)
    return loginThrottle.userWithPassword(key, user, password)
}

// Hashes without a user too, or the time it takes would tell which usernames exist
private suspend fun PasswordThrottle.userWithPassword(
    key: PasswordThrottle.Key,
    user: DeweyDatabaseUser?,
    password: String,
): DeweyDatabaseUser? {
    begin(key)
    val matches = withContext(hashing) { Argon2id.verify(user?.passwordHash ?: hashOfNobody, password) }
    if (!matches || user == null) return null
    succeeded(key)
    return user
}

internal suspend fun hashPassword(password: String): String = withContext(hashing) { Argon2id.hash(password) }
