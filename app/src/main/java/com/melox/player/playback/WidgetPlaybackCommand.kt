package com.melox.player.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.util.UUID

internal enum class WidgetPlaybackCommand {
    TOGGLE, PLAY, PAUSE, PREVIOUS, NEXT;

    val skipsTrack: Boolean get() = this == PREVIOUS || this == NEXT

    companion object {
        const val ACTION = "com.melox.player.action.WIDGET_PLAYBACK"
        private const val REQUEST = "widget_request"
        private val pending = mutableMapOf<String, WidgetPlaybackCommand>()

        // Called on the main thread from the private widget receiver. The exported session service
        // only accepts widget actions backed by a one-shot request in this process.
        fun start(context: Context, command: WidgetPlaybackCommand) {
            val request = UUID.randomUUID().toString()
            pending[request] = command
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java).setAction(ACTION).putExtra(REQUEST, request),
                )
            } catch (failure: RuntimeException) {
                pending.remove(request)
                throw failure
            }
        }

        fun take(intent: Intent): WidgetPlaybackCommand? = pending.remove(intent.getStringExtra(REQUEST))
    }
}
