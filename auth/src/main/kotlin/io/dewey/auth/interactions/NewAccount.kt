package io.dewey.auth.interactions

import io.dewey.auth.DeweyAuthConfig
import io.dewey.auth.utils.hashPassword
import io.dewey.openapi.ktor.errors.ErrorResponse

/** Refuses a username or password that breaks the rules, and hashes the password otherwise. */
internal suspend fun DeweyAuthConfig<*, *, *>.hashNewAccount(
    username: String,
    password: String,
): String {
    for ((meetsRequirement, message) in listOf(
        passwordMeetsRequirements(password),
        usernameMeetsRequirements(username),
    )) {
        if (!meetsRequirement) throw ErrorResponse.userError(message!!)
    }
    return hashPassword(password)
}
