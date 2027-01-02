package io.dewey.app

import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaButtonReceiver

// A play press after Android ended the app starts the playback service in the foreground, and Android declares the app
// not responding unless the service then shows its notification. It only shows one for a book that plays, so without
// a book to resume the press is ignored instead.
class MediaButtons : MediaButtonReceiver() {
    override fun shouldStartForegroundService(
        context: Context,
        intent: Intent,
    ) = ProgressSaver.hasBook(context)
}
