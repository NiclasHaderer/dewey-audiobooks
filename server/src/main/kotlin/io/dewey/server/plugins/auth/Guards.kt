package io.dewey.server.plugins.auth

object Guards {
    const val Admin = "admin"
    const val Normal = "normal"
    const val Media = "media"
    const val AdminMedia = "admin-media"

    const val NormalLogin = "normal-login"
    const val AdminLogin = "admin-login"

    val LoginOnly = setOf(NormalLogin, AdminLogin)
    val AdminOnly = setOf(Admin, AdminMedia, AdminLogin)

    // Media and sockets are opened by the browser itself, an <img>, <audio> or WebSocket that cannot set a header,
    // so they may send a cookie
    val CookieAllowed = setOf(Media, AdminMedia)

    val All = listOf(Normal, Media, AdminMedia, Admin) + LoginOnly
}
