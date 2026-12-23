package io.dewey.auth.utils

import io.dewey.auth.models.MAX_USERNAME_LENGTH
import io.dewey.openapi.ktor.errors.ErrorResponse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val MAX_FAILURES = 10
private val WINDOW = 1.minutes
private const val MAX_TRACKED = 10_000

/**
 * Refuses to check more than [MAX_FAILURES] wrong passwords for one [Key] within [WINDOW].
 *
 * The network is part of the key, so that somebody guessing alice's password does not keep alice from logging in.
 */
internal class PasswordThrottle {
    data class Key(
        val username: String,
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
        // One character more than any username has, so cutting one that was only made up never mixes it up with a real one
        val bounded = key.copy(username = key.username.take(MAX_USERNAME_LENGTH + 1))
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
