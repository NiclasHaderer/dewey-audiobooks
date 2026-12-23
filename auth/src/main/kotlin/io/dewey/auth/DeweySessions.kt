package io.dewey.auth

import kotlin.uuid.Uuid

/** Where the logins are kept. A session token is good for as long as its session is in here. */
interface DeweySessions {
    fun start(
        userId: Uuid,
        userAgent: String?,
    ): Uuid

    /** Called on every request made with a login. False if the session has ended. */
    fun recordUse(sessionId: Uuid): Boolean

    fun end(sessionId: Uuid)
}
