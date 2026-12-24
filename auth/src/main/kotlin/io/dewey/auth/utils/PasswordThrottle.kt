package io.dewey.auth.utils

import io.dewey.auth.models.MAX_USERNAME_LENGTH
import io.dewey.openapi.ktor.errors.ErrorResponse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val MAX_FAILURES = 10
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

    /** Counts the attempt before its password is checked, so parallel guesses cannot all pass before the first fails. */
    @Synchronized
    fun begin(key: Key) {
        val bounded = key.copy(account = key.account.take(MAX_USERNAME_LENGTH))
        if (attempts[bounded]?.let { it.since.elapsedNow() >= WINDOW } == true) attempts.remove(bounded)
        val current = attempts.getOrPut(bounded) { Attempts() }
        if (current.count >= MAX_FAILURES) {
            throw ErrorResponse.tooManyRequests("Too many failed attempts, try again in a minute")
        }
        current.count++
        if (attempts.size > MAX_TRACKED) attempts.remove(attempts.keys.first())
    }

    @Synchronized
    fun succeeded(key: Key) {
        attempts.remove(key)
    }
}
