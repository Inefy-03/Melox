package com.melox.player.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WidgetPlaybackCommand {
    TOGGLE, PLAY, PAUSE, PREVIOUS, NEXT;

    val skipsTrack: Boolean get() = this == PREVIOUS || this == NEXT

    companion object {
        const val ACTION = "com.melox.player.action.WIDGET_PLAYBACK"
        private const val REQUEST = "widget_request"
        private class Request(val command: WidgetPlaybackCommand) {
            val received = CompletableDeferred<Unit>()
        }

        private val pending = mutableMapOf<String, Request>()

        // Called on the main thread from the private widget receiver. The exported session service
        // only accepts widget actions backed by a one-shot request in this process.
        suspend fun start(context: Context, command: WidgetPlaybackCommand) {
            val request = UUID.randomUUID().toString()
            val action = Request(command)
            pending[request] = action
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java).setAction(ACTION).putExtra(REQUEST, request),
                )
                // Keep the receiver alive across a cold service start, within the broadcast timeout.
                withTimeoutOrNull(5_000L) { action.received.await() }
            } finally {
                pending.remove(request)
            }
        }

        fun take(intent: Intent): WidgetPlaybackCommand? {
            val action = pending.remove(intent.getStringExtra(REQUEST)) ?: return null
            action.received.complete(Unit)
            return action.command
        }
    }
}
