package io.dewey.app

import android.content.Context
import android.webkit.JavascriptInterface
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// What the page keeps in localStorage in a browser. The player and the downloads need the login and the settings while
// no page runs, so the app keeps them here instead.
class AppStorage(
    context: Context,
) {
    private val values = context.applicationContext.getSharedPreferences("dewey", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun getItem(key: String): String? = values.getString(key, null)

    @JavascriptInterface
    fun setItem(
        key: String,
        value: String,
    ) = values.edit().putString(key, value).apply()

    @JavascriptInterface
    fun removeItem(key: String) = values.edit().remove(key).apply()

    fun login(): Login? = getItem("dewey.login")?.let(::parseLogin)

    fun wholeBookProgress(): Boolean = getItem("dewey.app-settings")?.let(::parseWholeBookProgress) ?: false
}

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private class StoredLogin(
    val server: String,
    val token: String? = null,
)

internal fun parseLogin(stored: String): Login? {
    val login = json.decodeFromString<StoredLogin>(stored)
    return Login(
        server = login.server.toHttpUrlOrNull() ?: return null,
        token = login.token ?: return null,
    )
}

@Serializable
private class StoredSettings(
    val state: State,
) {
    @Serializable
    class State(
        val settings: Settings?,
    )

    @Serializable
    class Settings(
        val wholeBookProgress: Boolean = false,
    )
}

internal fun parseWholeBookProgress(stored: String): Boolean =
    json
        .decodeFromString<StoredSettings>(stored)
        .state.settings
        ?.wholeBookProgress ?: false

class Login(
    val server: HttpUrl,
    val token: String,
)
