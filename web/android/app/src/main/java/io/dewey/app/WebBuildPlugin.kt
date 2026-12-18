package io.dewey.app

import android.app.Activity
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.plugin.WebView
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

private const val BUILD_MANIFEST = "build.json"

private val VERSION = Regex("[0-9a-f]+")

@CapacitorPlugin(name = "WebBuild")
class WebBuildPlugin : Plugin() {
    private val downloads = Executors.newSingleThreadExecutor()

    private val builds get() = File(context.filesDir, "web-builds")

    @PluginMethod
    fun install(call: PluginCall) {
        val origin = call.getString("origin") ?: return call.reject("origin is required")
        val version = call.getString("version") ?: return call.reject("version is required")
        val files = call.getArray("files")?.toList<String>() ?: return call.reject("files is required")
        downloads.execute {
            try {
                val build = download(origin, version, files)
                // Capacitor starts on this folder from the next cold start on, until a new APK brings its own pages.
                context
                    .getSharedPreferences(WebView.WEBVIEW_PREFS_NAME, Activity.MODE_PRIVATE)
                    .edit()
                    .putString(WebView.CAP_SERVER_PATH, build.path)
                    .apply()
                removeBuildsOtherThan(build)
                call.resolve(JSObject().put("path", build.path))
            } catch (e: IOException) {
                call.reject("Could not download the pages of $origin: ${e.message}", e)
            }
        }
    }

    private fun download(
        origin: String,
        version: String,
        files: List<String>,
    ): File {
        // The version names a folder next to the app's other files and comes from whatever server was entered, so it
        // has to be the hash the build writes and nothing that could point elsewhere.
        if (!VERSION.matches(version)) throw IOException("$version is not a build version")
        val build = File(builds, version)
        if (build.isDirectory) return build
        // Files land in a scratch folder that only becomes the build once complete, so a build cut off halfway is
        // never started on.
        val partial = File(builds, "$version.partial").apply { deleteRecursively() }
        for (name in files) {
            val target = File(partial, name)
            // The names come from whatever server was entered, so none may write outside the build.
            if (!target.canonicalPath.startsWith(partial.canonicalPath + File.separator)) {
                throw IOException("$name is not inside the build")
            }
            target.parentFile!!.mkdirs()
            URL("$origin/$name").openStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }
        // The manifest lists every file but itself, and the pages read it to know which build they are.
        File(partial, BUILD_MANIFEST).writeText(JSONObject().put("version", version).put("files", JSONArray(files)).toString())
        if (!partial.renameTo(build)) throw IOException("Could not move the build into place")
        return build
    }

    // The running pages may still lazy-load from their folder, so that one stays until the next build replaces it.
    private fun removeBuildsOtherThan(build: File) {
        val running = bridge.serverBasePath
        builds.listFiles()?.filter { it != build && it.path != running }?.forEach { it.deleteRecursively() }
    }
}
