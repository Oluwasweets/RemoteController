package com.psremote.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.psremote.MainActivity
import com.psremote.R
import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.hub

/** Home-screen remote: d-pad, OK, back, home, rewind and play/pause. */
class RemoteWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val hub = context.hub
        update(context, hub.linkState.value, hub.targetName.value ?: hub.consoles.value.firstOrNull()?.nickname)
    }

    companion object {
        private const val SOURCE = 2

        private val KEYS = listOf(
            R.id.w_back to RemoteButton.CIRCLE,
            R.id.w_up to RemoteButton.UP,
            R.id.w_home to RemoteButton.PS,
            R.id.w_left to RemoteButton.LEFT,
            R.id.w_ok to RemoteButton.CROSS,
            R.id.w_right to RemoteButton.RIGHT,
            R.id.w_rewind to RemoteButton.REWIND,
            R.id.w_down to RemoteButton.DOWN,
            R.id.w_play to RemoteButton.PLAY_PAUSE,
        )

        /** Redraws every placed widget with the current connection state. */
        fun update(context: Context, state: LinkState, consoleName: String?) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, RemoteWidget::class.java)
            if (manager.getAppWidgetIds(component).isEmpty()) return

            val views = RemoteViews(context.packageName, R.layout.widget_remote)
            views.setTextViewText(R.id.w_title, consoleName ?: "PS5")
            views.setTextViewText(
                R.id.w_status,
                when (state) {
                    LinkState.Connected -> "● Connected"
                    is LinkState.Connecting -> "Connecting…"
                    is LinkState.Failed -> "Reconnecting…"
                    LinkState.Disconnected -> "Tap a key to connect"
                },
            )
            KEYS.forEach { (id, button) ->
                views.setOnClickPendingIntent(id, ControlReceiver.tapIntent(context, button, SOURCE))
            }
            val open = PendingIntent.getActivity(
                context, 20, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.w_header, open)
            manager.updateAppWidget(component, views)
        }
    }
}
