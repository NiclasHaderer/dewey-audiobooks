package io.dewey.app

import com.getcapacitor.Plugin
import com.getcapacitor.annotation.CapacitorPlugin

// The stores of the page read their values synchronously, which calls to a plugin can't do. Plugins are loaded before
// the page, so its first script already finds this.
@CapacitorPlugin(name = "AppStorage")
class AppStoragePlugin : Plugin() {
    override fun load() = bridge.webView.addJavascriptInterface(AppStorage(context), "appStorage")
}
