package io.dewey.app

import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "LaunchScreen")
class LaunchScreenPlugin : Plugin() {
    @PluginMethod
    fun hide(call: PluginCall) =
        activity.runOnUiThread {
            (activity as MainActivity).onPageRendered()
            call.resolve()
        }
}
