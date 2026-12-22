package io.dewey.auth.utils

import io.dewey.auth.models.MAX_USERNAME_LENGTH
import io.dewey.openapi.ktor.errors.ErrorResponse
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val MAX_FAILURES = 10
private val WINDOW = 1.minutes
private const val MAX_TRACKED = 10_000

/**
 * Refuses to check more than [MAX_FAILURES] wrong passwords for one username within [WINDOW].
 *
 * It counts by username and not by address, because behind a reverse proxy every client has the address of the proxy.
 * The price is that somebody guessing alice's password keeps alice from logging in as well while they do, which is why
 * the window is short. Sessions that already exist are not affected.
 */
internal class LoginThrottle {
    private class Attempts {
        val since = TimeSource.Monotonic.markNow()
        var count = 0
    }

    // Anyone can make up usernames, so beyond MAX_TRACKED the oldest one is forgotten
    private val attempts = LinkedHashMap<String, Attempts>()

    /** Counts the attempt before its password is checked, so parallel guesses cannot all pass before the first fails. */
    @Synchronized
    fun begin(username: String) {
        // One character more than any username has, so cutting one that was only made up never mixes it up with a real one
        val name = username.take(MAX_USERNAME_LENGTH + 1)
        if (attempts[name]?.let { it.since.elapsedNow() >= WINDOW } == true) attempts.remove(name)
        val current = attempts.getOrPut(name) { Attempts() }
        if (current.count >= MAX_FAILURES) {
            throw ErrorResponse.tooManyRequests("Too many failed attempts, try again in a minute")
        }
        current.count++
        if (attempts.size > MAX_TRACKED) attempts.remove(attempts.keys.first())
    }

    @Synchronized
    fun succeeded(username: String) {
        attempts.remove(username)
    }
}
