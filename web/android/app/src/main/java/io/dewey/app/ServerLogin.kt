package io.dewey.app

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

// Sends the login along with every request to the server. Track and download addresses come from the page and can still
// name an earlier server, which must not get this one's login.
class ServerLogin(
    private val login: () -> Login?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val login = login()?.takeIf { it.server.isOriginOf(request.url) } ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer ${login.token}").build())
    }

    private fun HttpUrl.isOriginOf(url: HttpUrl) = scheme == url.scheme && host == url.host && port == url.port
}
