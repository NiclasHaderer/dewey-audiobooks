package io.dewey.app

import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import java.io.IOException
import java.util.concurrent.Executors

// The page renews its session here, so the app has one renewal, which the player and the downloads share.
@CapacitorPlugin(name = "Session")
class SessionPlugin : Plugin() {
    private val renewals = Executors.newSingleThreadExecutor()

    @PluginMethod
    fun renew(call: PluginCall) =
        renewals.execute {
            val outcome =
                try {
                    ServerApi(context).renew()?.let { JSObject().put("accessToken", it) }
                        ?: JSObject().put("failed", "failed")
                } catch (_: IOException) {
                    JSObject().put("failed", "offline")
                }
            call.resolve(outcome)
        }
}
