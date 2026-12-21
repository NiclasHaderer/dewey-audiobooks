package io.dewey.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback

private const val LOCAL_NETWORK = "localNetwork"

@CapacitorPlugin(
    name = "LocalNetwork",
    permissions = [Permission(alias = LOCAL_NETWORK, strings = [Manifest.permission.ACCESS_LOCAL_NETWORK])],
)
class LocalNetworkPlugin : Plugin() {
    private val granted
        get() =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
                getPermissionState(LOCAL_NETWORK) == PermissionState.GRANTED

    private val couldAsk get() = activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)

    private var couldAskBefore = false

    @PluginMethod
    fun isGranted(call: PluginCall) {
        call.resolve(JSObject().put("granted", granted))
    }

    @PluginMethod
    fun request(call: PluginCall) {
        if (granted) return isGranted(call)
        couldAskBefore = couldAsk
        requestPermissionForAlias(LOCAL_NETWORK, call, "requested")
    }

    // Once the user has said no twice, Android answers for them without showing a dialog, and only the app's page in
    // the system settings can still grant it. Not asking before and not after is how that case shows.
    @PermissionCallback
    private fun requested(call: PluginCall) {
        if (!granted && !couldAskBefore && !couldAsk) {
            activity.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ),
            )
        }
        isGranted(call)
    }
}
