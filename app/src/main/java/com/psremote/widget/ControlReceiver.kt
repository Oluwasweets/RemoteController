package com.psremote.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.psremote.core.RemoteButton
import com.psremote.hub

/**
 * Button taps from outside the app: the notification, the home-screen widget and the
 * Quick Settings tile. When the PS5 isn't connected, a tap starts connecting instead.
 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TAP) return
        val button = intent.getStringExtra(EXTRA_BUTTON)
            ?.let { name -> RemoteButton.entries.firstOrNull { it.name == name } } ?: return
        val hub = context.hub
        if (hub.tap(button)) return
        val message = when {
            hub.consoles.value.isEmpty() || hub.accountId.value == null -> "Open PS remote to set up your PS5"
            else -> "Connecting to ${hub.consoles.value.first().nickname}…"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val ACTION_TAP = "com.psremote.TAP"
        private const val EXTRA_BUTTON = "button"

        /** A broadcast that taps [button]; [source] keeps the notification's and widget's intents apart. */
        fun tapIntent(context: Context, button: RemoteButton, source: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                source * 100 + button.ordinal,
                Intent(context, ControlReceiver::class.java).setAction(ACTION_TAP).putExtra(EXTRA_BUTTON, button.name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
