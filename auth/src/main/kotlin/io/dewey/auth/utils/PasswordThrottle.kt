package io.dewey.auth.utils

import io.dewey.auth.models.MAX_USERNAME_LENGTH
import io.dewey.openapi.ktor.errors.ErrorResponse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val MAX_ATTEMPTS = 10
private val WINDOW = 1.minutes
private const val MAX_TRACKED = 10_000

internal class PasswordThrottle {
    /** [account] is the id of a user that exists, because a name can be changed to start over. */
    data class Key(
        val account: String,
        val network: String? = null,
    )

    private class Attempts {
        val since = TimeSource.Monotonic.markNow()
        var count = 0
    }

    // Anyone can make up usernames, so beyond MAX_TRACKED the oldest one is forgotten
    private val attempts = LinkedHashMap<Key, Attempts>()

    /** Has to run before the password is checked, so parallel guesses cannot all pass before the first one is counted. */
    @Synchronized
    fun count(key: Key) {
        val bounded = key.bounded()
        if (attempts[bounded]?.let { it.since.elapsedNow() >= WINDOW } == true) attempts.remove(bounded)
        val current = attempts.getOrPut(bounded) { Attempts() }
        if (current.count >= MAX_ATTEMPTS) {
            throw ErrorResponse.tooManyRequests("Too many password attempts, try again in a minute")
        }
        current.count++
        if (attempts.size > MAX_TRACKED) attempts.remove(attempts.keys.first())
    }

    /** Whoever knows the password is not guessing, so using it often must not lock them out. */
    @Synchronized
    fun forget(key: Key) {
        attempts.remove(key.bounded())
    }

    private fun Key.bounded() = copy(account = account.take(MAX_USERNAME_LENGTH))
}
