package com.psremote.ui

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psremote.BuildConfig
import com.psremote.R
import com.psremote.RemoteHub
import com.psremote.core.RemoteButton
import com.psremote.data.HapticLevel
import com.psremote.data.ThemeMode
import com.psremote.data.UiSettings
import com.psremote.data.VolumeKeyAction
import com.psremote.widget.PlayPauseTile
import com.psremote.widget.RemoteTile
import com.psremote.widget.RemoteWidget

@Composable
fun SettingsScreen(vm: RemoteHub, snackbar: SnackbarHostState, onBack: () -> Unit, onPsnSignIn: () -> Unit) {
    val settings by vm.settings.settings.collectAsState()
    val account by vm.accountId.collectAsState()
    val presenceToken by vm.presenceToken.collectAsState()
    val presenceProblem by vm.presenceProblem.collectAsState()
    val nowPlaying by vm.nowPlaying.collectAsState()
    val context = LocalContext.current
    var editSlot by remember { mutableStateOf<Int?>(null) }
    fun update(change: (UiSettings) -> UiSettings) = vm.settings.update(change)

    Scaffold(
        containerColor = RemoteColors.Background,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) {
            ScreenHeader("Settings", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // ---------------------------------------------------------------- appearance
                Panel("Appearance") {
                    Label("Theme")
                    SegmentedSwitch(
                        options = ThemeMode.entries,
                        selected = settings.themeMode,
                        label = { it.label },
                        icon = {
                            when (it) {
                                ThemeMode.SYSTEM -> Icons.Rounded.PhoneAndroid
                                ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                ThemeMode.DARK -> Icons.Rounded.DarkMode
                            }
                        },
                        onSelect = { mode -> update { it.copy(themeMode = mode) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // ---------------------------------------------------------------- feel & layout
                Panel("Buttons") {
                    Label("Vibration on press")
                    SegmentedSwitch(
                        options = HapticLevel.entries,
                        selected = settings.haptics,
                        label = { it.label },
                        onSelect = { level -> update { it.copy(haptics = level) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SwitchRow("Large buttons", "Bigger keys on both remotes", settings.largeButtons) { on ->
                        update { it.copy(largeButtons = on) }
                    }
                    SwitchRow("Left-handed controller", "Face buttons on the left, d-pad on the right", settings.leftHanded) { on ->
                        update { it.copy(leftHanded = on) }
                    }
                }

                // ---------------------------------------------------------------- TV remote keys
                Panel("TV remote buttons", "Tap a key to choose what it does.") {
                    TvKeysEditor(settings.tvKeys, onEdit = { editSlot = it })
                    if (settings.tvKeys != UiSettings.DEFAULT_TV_KEYS) {
                        TextButton(onClick = { update { it.copy(tvKeys = UiSettings.DEFAULT_TV_KEYS) } }) { Text("Reset to default") }
                    }
                }

                // ---------------------------------------------------------------- volume keys
                Panel("Phone volume buttons", "Only while connected to the PS5 and the app is open.") {
                    VolumeKeyAction.entries.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(
                                    selected = settings.volumeKeys == option,
                                    role = Role.RadioButton,
                                    onClick = { update { it.copy(volumeKeys = option) } },
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.volumeKeys == option, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(option.label, fontSize = 15.sp, color = RemoteColors.OnKey)
                                Text(option.description, fontSize = 12.sp, color = RemoteColors.Muted)
                            }
                        }
                    }
                }

                // ---------------------------------------------------------------- what's playing
                Panel("What's playing", "Shown under the PS5's name and in the notification.") {
                    SwitchRow("Show what's playing", null, settings.showNowPlaying) { on ->
                        update { it.copy(showNowPlaying = on) }
                    }
                    if (settings.showNowPlaying) {
                        Text(
                            "Right now: " + (nowPlaying ?: "nothing reported"),
                            fontSize = 13.sp, color = RemoteColors.Muted,
                        )
                        val status = when {
                            presenceProblem != null -> presenceProblem!!
                            account == null -> "Sign in to PSN (Connect screen) to read your PSN status."
                            presenceToken -> "Using your PSN status. Your sign-in is kept encrypted on this phone; signing out deletes it."
                            else -> "Sign in to PSN again so the app can read your PSN status (your current sign-in only kept the account ID)."
                        }
                        Text(status, fontSize = 13.sp, color = if (presenceProblem != null) RemoteColors.Danger else RemoteColors.OnKey, lineHeight = 18.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!presenceToken) OutlinedButton(onClick = onPsnSignIn) { Text("Sign in to PSN") }
                            else TextButton(onClick = { vm.forgetPresenceToken() }) { Text("Forget PSN sign-in") }
                        }
                    }
                }

                // ---------------------------------------------------------------- quick access
                Panel("Quick access", "Control the PS5 without opening the app.") {
                    Text(
                        "• Notification: back, rewind, play/pause, fast-forward and home, also on the lock screen while connected.",
                        fontSize = 13.sp, color = RemoteColors.OnKey, lineHeight = 18.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            if (!pinWidget(context)) vm.showMessage("Long-press your home screen › Widgets › PS remote")
                        }) {
                            Icon(Icons.Rounded.Widgets, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add widget")
                        }
                        OutlinedButton(onClick = {
                            if (!addTiles(context)) vm.showMessage("Pull down Quick Settings › Edit (pencil) › drag the PS5 tiles in")
                        }) { Text("Add Quick Settings tiles") }
                    }
                }

                Text(
                    "PS remote ${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp, color = RemoteColors.Muted,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }

    editSlot?.let { slot ->
        KeyPickerDialog(
            current = settings.tvKeys[slot],
            onPick = { b ->
                update { s -> s.copy(tvKeys = s.tvKeys.toMutableList().also { it[slot] = b }) }
                editSlot = null
            },
            onDismiss = { editSlot = null },
        )
    }
}

/** Back arrow and title, matching the remote screen's header. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Back", onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = RemoteColors.OnKey) }
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = RemoteColors.OnKey)
    }
}

/** A rounded settings group with a title and optional explanation. */
@Composable
fun Panel(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(RemoteColors.Surface)
            .border(1.dp, RemoteColors.Outline, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = RemoteColors.OnKey)
            subtitle?.let { Text(it, fontSize = 12.sp, color = RemoteColors.Muted, lineHeight = 16.sp) }
        }
        content()
    }
}

@Composable
private fun Label(text: String) {
    Text(text, fontSize = 13.sp, color = RemoteColors.Muted, fontWeight = FontWeight.Medium)
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = RemoteColors.OnKey)
            subtitle?.let { Text(it, fontSize = 12.sp, color = RemoteColors.Muted) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = RemoteColors.Accent, uncheckedTrackColor = RemoteColors.SurfaceHigh),
        )
    }
}

/** The six TV remote keys as on the remote, each tappable to change it. */
@Composable
private fun TvKeysEditor(keys: List<RemoteButton>, onEdit: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(0..2, 3..5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { i ->
                    val b = keys[i]
                    val accent = i == 4
                    Column(
                        Modifier.width(88.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Change ${b.info().label}") { onEdit(i) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(if (accent) RemoteColors.Accent else RemoteColors.Key),
                                contentAlignment = Alignment.Center,
                            ) { ButtonFace(b, 22.dp, tint = if (accent) RemoteColors.OnAccent else RemoteColors.OnKey) }
                            Box(
                                Modifier.size(20.dp).clip(CircleShape).background(RemoteColors.SurfaceHigh),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Edit, null, tint = RemoteColors.Muted, modifier = Modifier.size(12.dp)) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(b.info().label, fontSize = 11.sp, color = RemoteColors.Muted, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyPickerDialog(current: RemoteButton, onPick: (RemoteButton) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RemoteColors.Surface,
        title = { Text("Choose a button") },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ASSIGNABLE_BUTTONS.forEach { b ->
                    val selected = b == current
                    val bg by animateColorAsState(if (selected) RemoteColors.Accent.copy(alpha = 0.18f) else RemoteColors.SurfaceHigh, label = "pick")
                    Column(
                        Modifier
                            .width(76.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .border(if (selected) 1.5.dp else 0.dp, if (selected) RemoteColors.Accent else RemoteColors.Outline, RoundedCornerShape(14.dp))
                            .clickable { onPick(b) }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { ButtonFace(b, 24.dp) }
                        Spacer(Modifier.height(4.dp))
                        Text(b.info().label, fontSize = 11.sp, color = RemoteColors.OnKey, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks the launcher to place the widget. False when the launcher can't, so the user is told how. */
private fun pinWidget(context: Context): Boolean {
    val manager = context.getSystemService(AppWidgetManager::class.java) ?: return false
    if (!manager.isRequestPinAppWidgetSupported) return false
    return manager.requestPinAppWidget(ComponentName(context, RemoteWidget::class.java), null, null)
}

/** Android 13+: offers both Quick Settings tiles in turn. False on older versions. */
private fun addTiles(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
    val icon = AndroidIcon.createWithResource(context, R.drawable.ic_tile_play_pause)
    sbm.requestAddTileService(
        ComponentName(context, PlayPauseTile::class.java),
        context.getString(R.string.tile_play_pause),
        icon,
        context.mainExecutor,
    ) {
        sbm.requestAddTileService(
            ComponentName(context, RemoteTile::class.java),
            context.getString(R.string.tile_remote),
            AndroidIcon.createWithResource(context, R.drawable.ic_tile_power),
            context.mainExecutor,
        ) {}
    }
    return true
}
