package io.dewey.app

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = BookPlayer.get(this)
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        session =
            MediaSession
                .Builder(this, player.sessionPlayer)
                .setSessionActivity(open)
                .setCallback(
                    object : HeadphoneButtons(player.sessionPlayer) {
                        override fun onPlaybackResumption(
                            mediaSession: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            isForPlayback: Boolean,
                        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                            if (!player.resumeStored()) {
                                return Futures
                                    .immediateFailedFuture(IllegalStateException("No book to resume"))
                            }
                            val item = player.sessionPlayer.currentMediaItem ?: MediaItem.EMPTY
                            return Futures
                                .immediateFuture(
                                    MediaSession.MediaItemsWithStartPosition(listOf(item), 0, C.TIME_UNSET),
                                )
                        }
                    },
                ).setBitmapLoader(
                    CacheBitmapLoader(
                        DataSourceBitmapLoader.Builder(this).setDataSourceFactory(player.dataSources).build(),
                    ),
                ).setMediaButtonPreferences(
                    listOf(
                        button(
                            CommandButton.ICON_SKIP_BACK_15,
                            Player.COMMAND_SEEK_BACK,
                            "Skip back 15 seconds",
                            CommandButton.SLOT_BACK,
                        ),
                        button(
                            CommandButton.ICON_SKIP_FORWARD_30,
                            Player.COMMAND_SEEK_FORWARD,
                            "Skip forward 30 seconds",
                            CommandButton.SLOT_FORWARD,
                        ),
                        button(
                            CommandButton.ICON_PREVIOUS,
                            Player.COMMAND_SEEK_TO_PREVIOUS,
                            "Previous chapter",
                            CommandButton.SLOT_OVERFLOW,
                        ),
                        button(
                            CommandButton.ICON_NEXT,
                            Player.COMMAND_SEEK_TO_NEXT,
                            "Next chapter",
                            CommandButton.SLOT_OVERFLOW,
                        ),
                    ),
                ).build()
    }

    private fun button(
        icon: Int,
        command: Int,
        name: String,
        slot: Int,
    ) = CommandButton
        .Builder(icon)
        .setPlayerCommand(command)
        .setDisplayName(name)
        .setSlots(slot)
        .build()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
