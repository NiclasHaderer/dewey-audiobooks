package io.dewey.app

import com.getcapacitor.JSObject
import com.getcapacitor.PluginCall
import kotlinx.serialization.json.Json

// What is read back from disk can be older than the installed app, which may no longer know all of its fields.
internal val appJson = Json { ignoreUnknownKeys = true }

// A property that equals its default is left out. A null one without a default reaches the page as null, which
// JSObject.put would leave out too.
internal inline fun <reified T> toPage(value: T) = JSObject(appJson.encodeToString(value))

internal inline fun <reified T> fromPage(value: JSObject): T = appJson.decodeFromString(value.toString())

// A JavaScript number arrives as an Integer, a Long or a Double depending on its value, and each of PluginCall's
// getters reads only some of them.
internal fun PluginCall.millis(name: String) = (data.opt(name) as? Number)?.toLong()
