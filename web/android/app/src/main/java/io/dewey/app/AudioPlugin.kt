package io.dewey.app

import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.google.common.util.concurrent.ListenableFuture

@CapacitorPlugin(name = "Audio")
class AudioPlugin : Plugin() {
    private val main = Handler(Looper.getMainLooper())

    // Nothing calls this controller. Connecting it is what starts PlaybackService, which shows the notification.
    private var controller: ListenableFuture<MediaController>? = null

    private val player get() = BookPlayer.get(context)

    private val onChange: (JSObject) -> Unit = { change -> notifyListeners("change", change) }

    private val onAction: (String, Double?) -> Unit = { action, seekTime ->
        notifyListeners("action", JSObject().put("action", action).put("seekTime", seekTime))
    }

    // A new page resumes its book by itself, so stop whatever the previous page left playing.
    override fun load() {
        main.post {
            if (player.onChange != null) player.unload()
            player.onChange = onChange
            player.session.onAction = onAction
        }
    }

    // Without a page, nothing loads the next file or saves the progress, so playback stops with it.
    //
    // When the app is reopened, the new activity can start before the old one is destroyed. The player then already
    // belongs to the new page, so leave it alone.
    override fun handleOnDestroy() {
        main.post {
            controller?.let(MediaController::releaseFuture)
            controller = null
            if (player.onChange !== onChange) return@post
            player.unload()
            player.onChange = null
            player.session.onAction = null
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

    @PluginMethod
    fun load(call: PluginCall) =
        onMain(call) { player ->
            controller ?: run {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                controller = MediaController.Builder(context, token).buildAsync()
            }
            call.getString("authorization")?.let(player::authorize)
            player.load(call.getString("src")!!, (call.getDouble("seek")!! * 1000).toLong(), call.getBoolean("autoplay")!!)
        }

    @PluginMethod
    fun authorize(call: PluginCall) = onMain(call) { it.authorize(call.getString("authorization")!!) }

    @PluginMethod
    fun unload(call: PluginCall) = onMain(call) { it.unload() }

    @PluginMethod
    fun setPlaying(call: PluginCall) = onMain(call) { it.setPlaying(call.getBoolean("playing")!!) }

    @PluginMethod
    fun seek(call: PluginCall) = onMain(call) { it.seek((call.getDouble("seconds")!! * 1000).toLong()) }

    @PluginMethod
    fun setSpeed(call: PluginCall) = onMain(call) { it.setSpeed(call.getFloat("speed")!!) }

    @PluginMethod
    fun setVolume(call: PluginCall) = onMain(call) { it.setVolume(call.getFloat("volume")!!) }

    @PluginMethod
    fun describe(call: PluginCall) = onMain(call) { it.session.describe(call.getObject("metadata")?.let(BookPlayer::metadata)) }

    @PluginMethod
    fun place(call: PluginCall) = onMain(call) { it.session.place(call.getObject("timeline")) }
}
