package io.dewey.app

import androidx.appcompat.app.AppCompatDelegate
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "Appearance")
class AppearancePlugin : Plugin() {
    // Everything Android draws around the page, such as the system bars, takes its colors from the night mode.
    @PluginMethod
    fun setTheme(call: PluginCall) {
        val mode =
            when (call.getString("theme")) {
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        activity.runOnUiThread {
            AppCompatDelegate.setDefaultNightMode(mode)
            bridge.webView.setBackgroundColor(activity.getColor(R.color.app_background))
            call.resolve()
        }
    }
}
