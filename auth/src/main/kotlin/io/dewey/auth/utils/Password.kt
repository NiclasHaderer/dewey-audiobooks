package io.dewey.auth.utils

import io.dewey.argon2.Argon2id
import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.models.DeweyDatabaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Every hash takes 64 MiB and tens of milliseconds. Anyone may ask for one by logging in, so only a few run at a time,
// and none on the threads that answer the other requests.
private val hashing =
    Dispatchers.IO.limitedParallelism((Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1))

private val hashOfNobody by lazy { Argon2id.hash("") }

internal suspend fun DeweyAuthConfig<*, *, *>.passwordMatches(
    password: String,
    user: DeweyDatabaseUser,
): Boolean = userWithPassword(user.username, user, password) != null

/** [user] if the [password] is theirs. Takes as long without a user, or the time would tell which usernames exist. */
internal suspend fun DeweyAuthConfig<*, *, *>.userWithPassword(
    username: String,
    user: DeweyDatabaseUser?,
    password: String,
): DeweyDatabaseUser? {
    loginThrottle.begin(username)
    val matches = withContext(hashing) { Argon2id.verify(user?.passwordHash ?: hashOfNobody, password) }
    if (!matches || user == null) return null
    loginThrottle.succeeded(username)
    return user
}

internal suspend fun hashPassword(password: String): String = withContext(hashing) { Argon2id.hash(password) }
