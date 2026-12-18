package io.dewey.app

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

// Shows the player in the notification, on the lock screen and to Bluetooth devices, and keeps the app in the
// foreground while it plays. Skipping by seconds comes first, as an audiobook needs, and chapters sit beside it.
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
                .Builder(this, player.session)
                .setSessionActivity(open)
                // Covers come from the server, so they load with the same authorization as the audio.
                .setBitmapLoader(
                    CacheBitmapLoader(DataSourceBitmapLoader.Builder(this).setDataSourceFactory(player.dataSources).build()),
                ).setMediaButtonPreferences(
                    listOf(
                        button(CommandButton.ICON_SKIP_BACK, Player.COMMAND_SEEK_BACK, "Skip back", CommandButton.SLOT_BACK),
                        button(
                            CommandButton.ICON_SKIP_FORWARD,
                            Player.COMMAND_SEEK_FORWARD,
                            "Skip forward",
                            CommandButton.SLOT_FORWARD,
                        ),
                        button(
                            CommandButton.ICON_PREVIOUS,
                            Player.COMMAND_SEEK_TO_PREVIOUS,
                            "Previous chapter",
                            CommandButton.SLOT_OVERFLOW,
                        ),
                        button(CommandButton.ICON_NEXT, Player.COMMAND_SEEK_TO_NEXT, "Next chapter", CommandButton.SLOT_OVERFLOW),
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
