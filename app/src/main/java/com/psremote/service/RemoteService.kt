package com.psremote.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.psremote.MainActivity
import com.psremote.R
import android.widget.RemoteViews
import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.hub
import com.psremote.widget.ControlReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the PS5 connection alive while the app is in the background or the phone is locked,
 * and shows its status (with a Disconnect button) in a persistent notification.
 */
class RemoteService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            hub.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, build("Connecting…"), type)
        } catch (e: Exception) {
            Log.w("PSRemote", "Couldn't start foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = scope.launch {
                combine(hub.linkState, hub.targetName, hub.nowPlaying) { s, name, _ -> s to name }.collect { (s, name) ->
                    val target = name ?: "PS5"
                    val text = when (s) {
                        LinkState.Connected -> "Connected to $target" + (hub.nowPlaying.value?.let { " · $it" } ?: "")
                        is LinkState.Connecting -> s.message
                        is LinkState.Failed -> "Reconnecting to $target…"
                        LinkState.Disconnected -> "Not connected"
                    }
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(text))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun build(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 1, Intent(this, RemoteService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Remote buttons right in the notification, so the PS5 can be paused from the lock screen.
        val keys = RemoteViews(packageName, R.layout.notification_controls).also(::bindKeys)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PS remote")
            .setContentText(text)
            .setSubText(text)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(keys)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Disconnect", disconnect)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun bindKeys(views: RemoteViews) {
        listOf(
            R.id.n_back to RemoteButton.CIRCLE,
            R.id.n_rewind to RemoteButton.REWIND,
            R.id.n_play to RemoteButton.PLAY_PAUSE,
            R.id.n_forward to RemoteButton.FAST_FORWARD,
            R.id.n_home to RemoteButton.PS,
        ).forEach { (id, button) -> views.setOnClickPendingIntent(id, ControlReceiver.tapIntent(this, button, SOURCE)) }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        // The old low-importance channel was hidden from the lock screen ("silent" notifications).
        nm.deleteNotificationChannel("connection")
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                // Default importance so it shows on the lock screen; no sound or vibration.
                NotificationChannel(CHANNEL_ID, "PS5 remote controls", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Remote buttons while connected, also on the lock screen"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "remote_controls"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_DISCONNECT = "com.psremote.DISCONNECT"
        private const val SOURCE = 1

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, RemoteService::class.java)) }
                .onFailure { Log.w("PSRemote", "startForegroundService failed", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RemoteService::class.java))
        }
    }
}
