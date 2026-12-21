package io.dewey.app

import android.content.Context
import android.util.Base64
import android.webkit.CookieManager
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// Talks to the server with the page's session while no page may run. It renews the access token, the page's as well,
// with the refresh cookie the page's login left in the WebView's cookie jar, and hands the new one to the page's store.
class ServerApi(
    context: Context,
) {
    private val context = context.applicationContext

    class Failed(
        val status: Int,
    ) : IOException("The server answered $status")

    fun origin(): String? = AppStore.get(context, AppStore.SERVER)?.takeIf { it.isNotEmpty() }

    // Blocks on a renewal, so it is only called off the main thread.
    fun authorization(): String? {
        val token = storedToken() ?: return null
        val current = if (dueForRenewal(token)) renew() else token
        return current?.let { "Bearer $it" }
    }

    fun send(
        method: String,
        path: String,
        body: JSONObject? = null,
    ) {
        val status = request(method, path, body, authorization())
        if (status != HttpURLConnection.HTTP_UNAUTHORIZED) return check(status)
        check(request(method, path, body, renew()?.let { "Bearer $it" }))
    }

    // The page stores no token once logged out, while its refresh cookie can outlive the logout when the logout request
    // fails, so the session renews only while a token is stored.
    private fun storedToken() = AppStore.state(context, AppStore.SESSION)?.optString("accessTokenStr")?.takeIf { it.isNotEmpty() }

    private fun check(status: Int) {
        if (status !in 200..299) throw Failed(status)
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject?,
        authorization: String?,
    ): Int {
        val connection = open(path)
        try {
            connection.requestMethod = method
            authorization?.let { connection.setRequestProperty("Authorization", it) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private fun open(path: String): HttpURLConnection {
        val origin = origin() ?: throw IOException("No server is set")
        return (URL(origin + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
    }

    // The app's one renewal, for the page as well, so two renewals never race to store their token. Null when the server
    // refused it, and an IOException when the server could not be reached.
    fun renew(): String? =
        synchronized(renewal) {
            storedToken() ?: return null
            val origin = origin() ?: return null
            val url = origin + REFRESH
            val connection = open(REFRESH)
            try {
                connection.requestMethod = "POST"
                // The WebView's cookie jar is not Java's, so the cookie goes over by hand and comes back the same way.
                val cookies = CookieManager.getInstance()
                cookies.getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
                connection.headerFields["Set-Cookie"]?.forEach { cookies.setCookie(url, it) }
                cookies.flush()
                val token = JSONObject(connection.inputStream.bufferedReader().readText()).getString("accessToken")
                storedToken() ?: return null
                AppStore.setState(
                    context,
                    AppStore.SESSION,
                    JSONObject().put("loggedIn", true).put("accessTokenStr", token),
                    SESSION_VERSION,
                )
                token
            } finally {
                connection.disconnect()
            }
        }

    private fun dueForRenewal(token: String): Boolean {
        val payload = token.split(".").getOrNull(1) ?: return true
        val expiresAt =
            runCatching {
                JSONObject(String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))).getLong("exp")
            }.getOrNull() ?: return true
        return expiresAt * 1000 - RENEW_LEEWAY_MS <= System.currentTimeMillis()
    }

    private companion object {
        const val REFRESH = "/api/auth/user/refresh"
        const val SESSION_VERSION = 1
        const val TIMEOUT_MS = 30_000
        const val RENEW_LEEWAY_MS = 30_000L
        val renewal = Any()
    }
}
