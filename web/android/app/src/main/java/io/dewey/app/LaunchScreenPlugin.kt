package io.dewey.app

import android.webkit.WebView
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "LaunchScreen")
class LaunchScreenPlugin : Plugin() {
    // The page asks once it has rendered, which is before the WebView can draw it.
    @PluginMethod
    fun hide(call: PluginCall) =
        activity.runOnUiThread {
            bridge.webView.postVisualStateCallback(
                0,
                object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        (activity as MainActivity).pageDrawable = true
                        call.resolve()
                    }
                },
            )
        }
}
