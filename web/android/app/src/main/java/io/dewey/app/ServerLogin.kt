package io.dewey.app

import okhttp3.Authenticator
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

// Sends the login along with every request to the server, and renews it once when the server refuses it. Track and
// download addresses come from the page and can still name an earlier server, which must not get this one's login.
class ServerLogin(
    private val server: () -> HttpUrl?,
    private val token: () -> String?,
    private val renew: () -> String?,
) : Interceptor,
    Authenticator {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = if (isForServer(request.url)) token() else null
        return chain.proceed(if (token == null) request else request.withToken(token))
    }

    override fun authenticate(
        route: Route?,
        response: Response,
    ): Request? {
        if (response.request.header(AUTHORIZATION) == null || response.priorResponse != null) return null
        return renew()?.let { response.request.withToken(it) }
    }

    private fun isForServer(url: HttpUrl): Boolean {
        val server = server() ?: return false
        return url.scheme == server.scheme && url.host == server.host && url.port == server.port
    }

    private fun Request.withToken(token: String) = newBuilder().header(AUTHORIZATION, "Bearer $token").build()

    private companion object {
        const val AUTHORIZATION = "Authorization"
    }
}
