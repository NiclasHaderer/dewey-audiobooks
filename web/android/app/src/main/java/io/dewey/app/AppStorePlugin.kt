package io.dewey.app

import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "AppStore")
class AppStorePlugin : Plugin() {
    override fun load() {
        AppStore.onNativeChange = { key, value -> notifyListeners("change", JSObject().put("key", key).put("value", value)) }
    }

    @PluginMethod
    fun load(call: PluginCall) {
        val entries = JSObject()
        AppStore.all(context).forEach { (key, value) -> entries.put(key, value) }
        call.resolve(JSObject().put("entries", entries))
    }

    @PluginMethod
    fun set(call: PluginCall) {
        AppStore.set(context, call.getString("key")!!, call.getString("value"))
        call.resolve()
    }
}
