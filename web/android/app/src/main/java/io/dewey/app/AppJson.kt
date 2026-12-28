package io.dewey.app

import com.getcapacitor.JSObject
import kotlinx.serialization.json.Json

// What is read back from disk can be older than the installed app, which may no longer know all of its fields.
internal val appJson = Json { ignoreUnknownKeys = true }

// A property that equals its default is left out. A null one without a default reaches the page as null, which
// JSObject.put would leave out too.
internal inline fun <reified T> toPage(value: T) = JSObject(appJson.encodeToString(value))

internal inline fun <reified T> fromPage(value: JSObject): T = appJson.decodeFromString(value.toString())
