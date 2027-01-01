package io.dewey.app

import android.content.Intent
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Makes a double press on headphones skip forward a bit instead of a whole chapter. Many Bluetooth headphones turn a
// double press into "next track" and a triple press into "previous track". Others, mostly wired ones, just send the
// play button twice.
open class HeadphoneButtons(
    private val player: Player,
) : MediaSession.Callback {
    private val scope = MainScope()

    private var firstPress: Job? = null

    override fun onMediaButtonEvent(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        intent: Intent,
    ): Boolean {
        // Before Android 13, the notification's buttons arrive here too. Its chapter buttons should still change
        // chapters.
        if (session.isMediaNotificationController(controllerInfo)) return false
        val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
        if (player.mediaItemCount == 0 || key.action != KeyEvent.ACTION_DOWN || key.repeatCount > 0) return false
        when (key.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT -> player.seekForward()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> player.seekBack()
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> pressPlay()
            else -> return false
        }
        return true
    }

    // Media3 can tell a double press apart too, but it always goes to the next chapter then.
    //
    // Only pausing waits to see whether a second press follows, because a double press means to keep playing. Starting
    // does not wait, as a second press then just skips forward in the book that is already playing.
    private fun pressPlay() {
        val first = firstPress
        if (first != null) {
            first.cancel()
            firstPress = null
            player.seekForward()
            return
        }
        val starting = Util.shouldShowPlayButton(player)
        if (starting) Util.handlePlayButtonAction(player)
        firstPress =
            scope.launch {
                delay(ViewConfiguration.getDoubleTapTimeout().toLong())
                firstPress = null
                if (!starting) Util.handlePauseButtonAction(player)
            }
    }
}
