package com.psremote.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.psremote.MainActivity
import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.hub

object QuickTiles {
    /** Asks the system to redraw our tiles (it only does so while the shade is open). */
    fun refresh(context: Context) {
        listOf(RemoteTile::class.java, PlayPauseTile::class.java).forEach {
            runCatching { TileService.requestListeningState(context, ComponentName(context, it)) }
        }
    }

    internal fun statusText(context: Context): String {
        val hub = context.hub
        return when (hub.linkState.value) {
            LinkState.Connected -> hub.targetName.value ?: "Connected"
            is LinkState.Connecting -> "Connecting…"
            is LinkState.Failed -> "Reconnecting…"
            LinkState.Disconnected -> "Not connected"
        }
    }
}

/** Opens the app and collapses the shade (the app reconnects to the last PS5 when it opens). */
@SuppressLint("StartActivityAndCollapseDeprecated")
private fun TileService.openApp() {
    val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    if (Build.VERSION.SDK_INT >= 34) {
        startActivityAndCollapse(PendingIntent.getActivity(this, 30, intent, PendingIntent.FLAG_IMMUTABLE))
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}

private fun Tile.show(active: Boolean, subtitleText: String) {
    state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = subtitleText
    updateTile()
}

/** "PS5 remote": shows the connection and opens the remote. */
class RemoteTile : TileService() {
    override fun onStartListening() {
        qsTile?.show(hub.isConnected, QuickTiles.statusText(this))
    }

    override fun onClick() = openApp()
}

/** "PS5 play/pause": pauses or resumes without opening the app; connects first if needed. */
class PlayPauseTile : TileService() {
    override fun onStartListening() {
        qsTile?.show(hub.isConnected, if (hub.isConnected) "Tap to play / pause" else QuickTiles.statusText(this))
    }

    override fun onClick() {
        if (hub.isConnected) hub.tap(RemoteButton.PLAY_PAUSE) else openApp()
    }
}
