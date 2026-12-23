package io.dewey.auth.models

enum class DeweyJwtTypes(
    val type: String,
) {
    Session("session"),
    AccessToken("access-token"),
}
