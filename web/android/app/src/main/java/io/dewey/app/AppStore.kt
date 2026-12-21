package io.dewey.app

import android.content.Context
import org.json.JSONObject

// The page's persisted state, kept natively so the player and the downloads read the same server, session and
// settings while no page runs. Each value is the JSON the page's store persists under the same key.
object AppStore {
    const val SERVER = "dewey.server"
    const val SESSION = "dewey.session"
    const val APP_SETTINGS = "dewey.app-settings"

    private const val NAME = "dewey"

    // Only changes made natively reach the page, which already knows its own.
    var onNativeChange: ((key: String, value: String?) -> Unit)? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun all(context: Context): Map<String, String> =
        prefs(context).all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun get(
        context: Context,
        key: String,
    ): String? = prefs(context).getString(key, null)

    fun set(
        context: Context,
        key: String,
        value: String?,
    ) {
        prefs(context).edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }

    fun setNatively(
        context: Context,
        key: String,
        value: String?,
    ) {
        set(context, key, value)
        onNativeChange?.invoke(key, value)
    }

    // A store persists its state under "state", next to the version it was written with.
    fun state(
        context: Context,
        key: String,
    ): JSONObject? = get(context, key)?.let { runCatching { JSONObject(it).optJSONObject("state") }.getOrNull() }

    fun setState(
        context: Context,
        key: String,
        state: JSONObject,
        version: Int,
    ) = setNatively(context, key, JSONObject().put("state", state).put("version", version).toString())
}
