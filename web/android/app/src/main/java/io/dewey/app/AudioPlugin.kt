package io.dewey.app

import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@CapacitorPlugin(name = "Audio")
class AudioPlugin : Plugin() {
    private val main = Handler(Looper.getMainLooper())

    // Media3 only runs the playback service, and with it the notification, while something is connected to it.
    private var controller: ListenableFuture<MediaController>? = null

    private val player get() = BookPlayer.get(context)

    private val onChange: (BookPlayer.Change) -> Unit = { change -> notifyListeners("change", toPage(change)) }

    override fun load() {
        main.post {
            player.onChange = onChange
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            controller = MediaController.Builder(context, token).buildAsync()
        }
    }

    override fun handleOnDestroy() {
        main.post {
            controller?.let(MediaController::releaseFuture)
            controller = null
            // When the app is reopened, the new activity can start before the old one is destroyed.
            if (player.onChange === onChange) player.onChange = null
        }
    }

    private fun onMain(
        call: PluginCall,
        block: (BookPlayer) -> Unit,
    ) = main.post {
        try {
            block(player)
            call.resolve()
        } catch (e: Exception) {
            call.reject(e.message ?: e.toString(), e)
        }
    }

    @Serializable
    private class Current(
        val snapshot: BookPlayer.Snapshot,
        val pageBook: JsonElement? = null,
    )

    @PluginMethod
    fun current(call: PluginCall) =
        main.post {
            player.resumeStored()
            call.resolve(toPage(Current(player.snapshot(), player.book?.pageBook)))
        }

    @PluginMethod
    fun load(call: PluginCall) =
        onMain(call) { player ->
            player.load(fromPage(call.getObject("book")!!), call.millis("positionMs")!!, call.getBoolean("autoplay")!!)
        }

    @PluginMethod
    fun unload(call: PluginCall) = onMain(call) { it.unload(call.getBoolean("sync")!!) }

    @PluginMethod
    fun setPlaying(call: PluginCall) = onMain(call) { it.setPlaying(call.getBoolean("playing")!!) }

    @PluginMethod
    fun seek(call: PluginCall) = onMain(call) { it.seek(call.millis("positionMs")!!) }

    @PluginMethod
    fun setSpeed(call: PluginCall) = onMain(call) { it.setSpeed(call.getFloat("speed")!!) }

    @PluginMethod
    fun setVolume(call: PluginCall) = onMain(call) { it.setVolume(call.getFloat("volume")!!) }

    @PluginMethod
    fun sleep(call: PluginCall) = onMain(call) { it.sleep(call.millis("endsAt"), call.getBoolean("afterChapter")!!) }

    // A JavaScript number arrives as an Integer, a Long or a Double depending on its value, and each of PluginCall's
    // getters reads only some of them.
    private fun PluginCall.millis(name: String) = (data.opt(name) as? Number)?.toLong()
}
