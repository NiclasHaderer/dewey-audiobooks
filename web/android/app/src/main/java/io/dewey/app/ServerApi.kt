package io.dewey.app

import android.content.Context
import android.util.Base64
import android.webkit.CookieManager
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.time.Duration

class ServerApi(
    context: Context,
) {
    private val context = context.applicationContext

    class Failed(
        val status: Int,
    ) : IOException("The server answered $status")

    // Renewing the login blocks, so its requests only run off the main thread.
    val client: OkHttpClient =
        ServerLogin(::server, ::currentToken, ::renew).let {
            withoutLogin
                .newBuilder()
                .addInterceptor(it)
                .authenticator(it)
                .build()
        }

    fun send(
        method: String,
        path: String,
        body: JSONObject,
    ) {
        val request = request(path).method(method, body.toString().toRequestBody(JSON)).build()
        client.newCall(request).execute().use { if (!it.isSuccessful) throw Failed(it.code) }
    }

    private fun server(): HttpUrl? = AppStore.get(context, AppStore.SERVER)?.toHttpUrlOrNull()

    private fun request(path: String): Request.Builder {
        val url = server()?.resolve(path) ?: throw IOException("No server is set")
        return Request.Builder().url(url)
    }

    // The page stores no token once logged out, while its refresh cookie can outlive the logout when the logout request
    // fails, so the session renews only while a token is stored.
    private fun storedToken() = AppStore.state(context, AppStore.SESSION)?.optString("accessTokenStr")?.takeIf { it.isNotEmpty() }

    private fun currentToken(): String? = storedToken()?.let { if (dueForRenewal(it)) renew() else it }

    // The app's one renewal, for the page as well, so two renewals never race to store their token. Null when the server
    // refused it, and an IOException when the server could not be reached.
    fun renew(): String? =
        synchronized(renewal) {
            storedToken() ?: return null
            val request = request(REFRESH).post(RequestBody.EMPTY)
            val url = request.build().url.toString()
            // The WebView's cookie jar is not OkHttp's, so the cookie goes over by hand and comes back the same way.
            val cookies = CookieManager.getInstance()
            cookies.getCookie(url)?.let { request.header("Cookie", it) }
            withoutLogin.newCall(request.build()).execute().use { response ->
                if (response.code == HttpURLConnection.HTTP_UNAUTHORIZED) return null
                if (!response.isSuccessful) throw Failed(response.code)
                val token =
                    try {
                        JSONObject(response.body.string()).getString("accessToken")
                    } catch (e: JSONException) {
                        // Something else can answer in the server's place, such as the login page of a hotel Wi-Fi.
                        throw IOException("The server's answer has no access token", e)
                    }
                response.headers("Set-Cookie").forEach { cookies.setCookie(url, it) }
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
        const val RENEW_LEEWAY_MS = 30_000L
        val JSON = "application/json".toMediaType()
        val renewal = Any()

        // A followed redirect would take the refresh cookie along to whatever host it points to.
        val withoutLogin =
            OkHttpClient
                .Builder()
                .followRedirects(false)
                .connectTimeout(Duration.ofSeconds(8))
                .readTimeout(Duration.ofSeconds(30))
                .build()
    }
}
