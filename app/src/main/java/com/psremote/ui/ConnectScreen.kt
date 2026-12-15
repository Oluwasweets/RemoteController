package com.psremote.ui

import com.psremote.RemoteHub
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.psremote.core.LinkState
import com.psremote.data.RegisteredConsole
import com.psremote.discovery.DiscoveredConsole
import com.psremote.psn.PsnAuth
import com.psremote.remoteplay.RemotePlayTransport

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(vm: RemoteHub, snackbar: SnackbarHostState, onBack: () -> Unit, onPsnSignIn: () -> Unit) {
    val busy by vm.busy.collectAsState()
    LaunchedEffect(Unit) { vm.search() }

    Scaffold(
        containerColor = RemoteColors.Background,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding().imePadding()) {
            ScreenHeader("Connect to PS5", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AnimatedVisibility(busy != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    BusyRow(busy.orEmpty())
                }
                RemotePlayCard(vm, onPsnSignIn, onConnected = onBack)
                Text(
                    "Only button presses are sent. The PS5 stays on your normal Wi-Fi and internet, and nothing is streamed to the phone.",
                    fontSize = 12.sp, color = RemoteColors.Muted, lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BusyRow(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RemoteColors.Accent.copy(alpha = 0.12f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = RemoteColors.Accent)
        Spacer(Modifier.width(12.dp))
        Text(text, color = RemoteColors.OnKey)
    }
}

@Composable
private fun Section(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RemoteColors.Surface)
            .border(1.dp, RemoteColors.Outline, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(RemoteColors.Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = RemoteColors.Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = RemoteColors.OnKey)
                Text(subtitle, fontSize = 12.sp, color = RemoteColors.Muted, lineHeight = 16.sp)
            }
        }
        content()
    }
}

@Composable
private fun StatusLine(link: LinkState) {
    val (color, text) = when (link) {
        is LinkState.Connected -> RemoteColors.Ok to "Connected"
        is LinkState.Connecting -> RemoteColors.Accent to link.message
        is LinkState.Failed -> RemoteColors.Danger to link.message
        LinkState.Disconnected -> RemoteColors.Muted to "Not connected"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 14.sp)
    }
}

// --------------------------------------------------------------------------- Remote Play

@Composable
private fun RemotePlayCard(vm: RemoteHub, onPsnSignIn: () -> Unit, onConnected: () -> Unit) {
    val transport by vm.transport.collectAsState()
    val link by vm.linkState.collectAsState()
    val account by vm.accountId.collectAsState()
    val consoles by vm.consoles.collectAsState()
    val discovered by vm.discovered.collectAsState()
    val searching by vm.searching.collectAsState()
    var pairTarget by remember { mutableStateOf<DiscoveredConsole?>(null) }
    var manualId by remember { mutableStateOf(false) }
    var manualIp by remember { mutableStateOf("") }
    val active = transport is RemotePlayTransport
    var requested by remember { mutableStateOf(false) }

    LaunchedEffect(active, link, requested) { if (requested && active && link is LinkState.Connected) onConnected() }

    Section(Icons.Rounded.Wifi, "Wi-Fi (Remote Play)", "Full controller including the PS button, wake and rest mode. Needs a one-time pairing.") {
        if (!vm.remotePlayAvailable) {
            Text(
                "The Remote Play engine isn't included in this build yet (see README → \"Remote Play engine\"). You can still find your PS5 below.",
                fontSize = 13.sp, color = RemoteColors.Muted,
            )
        }
        if (active) StatusLine(link)

        // PSN account
        Text("PlayStation Network account", fontWeight = FontWeight.SemiBold)
        if (account == null) {
            Text(
                "Pairing needs your PSN account ID. Sign in with the account you use on the PS5. Your password only goes to Sony; " +
                    "this phone keeps the account ID and an encrypted sign-in token for \"What's playing\".",
                fontSize = 13.sp, color = RemoteColors.OnKey, lineHeight = 18.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPsnSignIn) { Text("Sign in to PSN") }
                TextButton(onClick = { manualId = true }) { Text("Enter ID") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(vm.onlineName ?: PsnAuth.accountIdToBase64(account!!), Modifier.weight(1f), fontSize = 14.sp)
                TextButton(onClick = { vm.signOut() }) { Text("Sign out") }
            }
        }

        HorizontalDivider(color = RemoteColors.SurfaceHigh)

        // Paired consoles
        if (consoles.isNotEmpty()) {
            Text("Paired", fontWeight = FontWeight.SemiBold)
            consoles.forEach { c ->
                val live = discovered.firstOrNull { it.hostId == c.hostId }
                PairedRow(c, live,
                    onConnect = { requested = true; vm.connectRemotePlay(c) },
                    onWake = { vm.wake(c) },
                    onRemove = { vm.removeConsole(c) },
                    enabled = vm.remotePlayAvailable && account != null)
            }
        }

        // Unpaired consoles on the network
        val unpaired = discovered.filter { d -> consoles.none { it.hostId == d.hostId } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("On this network", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (searching) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else TextButton(onClick = { vm.search() }) { Text("Search") }
        }
        if (unpaired.isEmpty() && !searching) {
            Text(if (discovered.isEmpty()) "No PS5 found yet." else "No other PS5 found.", fontSize = 13.sp, color = RemoteColors.Muted)
        }
        unpaired.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name)
                    Text("${d.host} · ${if (d.awake) "On" else "Rest mode"}", fontSize = 12.sp, color = RemoteColors.Muted)
                }
                TextButton(onClick = { pairTarget = d }, enabled = vm.remotePlayAvailable && account != null) { Text("Pair") }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = manualIp,
                onValueChange = { manualIp = it.filter { ch -> ch.isDigit() || ch == '.' } },
                label = { Text("PS5 IP address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { vm.search(manualIp) }, enabled = manualIp.count { it == '.' } == 3) { Text("Find") }
        }
        Text("The IP is on the PS5 under Settings › Network › Connection Status.", fontSize = 12.sp, color = RemoteColors.Muted)

        if (active) TextButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
    }

    pairTarget?.let { target ->
        PairDialog(target, onDismiss = { pairTarget = null }, onPair = { pin -> vm.register(target, pin); pairTarget = null })
    }
    if (manualId) {
        ManualIdDialog(onDismiss = { manualId = false }, onSave = { text ->
            val code = extractPsnCode(text)
            if (code != null) {
                vm.completePsnSignIn(code)
                manualId = false
            } else if (vm.setAccountIdManually(text)) {
                manualId = false
            }
        })
    }
}

@Composable
private fun PairedRow(c: RegisteredConsole, live: DiscoveredConsole?, onConnect: () -> Unit, onWake: () -> Unit, onRemove: () -> Unit, enabled: Boolean) {
    var confirmRemove by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.nickname)
            val status = when {
                live == null -> "Not found"
                live.awake -> "On" + (live.runningApp?.let { " · $it" } ?: "")
                else -> "Rest mode"
            }
            Text("${live?.host ?: c.host} · $status", fontSize = 12.sp, color = RemoteColors.Muted)
        }
        if (live != null && !live.awake) TextButton(onClick = onWake) { Text("Wake") }
        Button(onClick = onConnect, enabled = enabled) { Text("Connect") }
    }
    TextButton(onClick = { confirmRemove = true }) { Text("Forget ${c.nickname}", fontSize = 12.sp, color = RemoteColors.Muted) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Forget ${c.nickname}?") },
            text = { Text("You'll need a new pairing code to use Wi-Fi mode with it again.") },
            confirmButton = { TextButton(onClick = { onRemove(); confirmRemove = false }) { Text("Forget") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PairDialog(target: DiscoveredConsole, onDismiss: () -> Unit, onPair: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pair with ${target.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("On the PS5 go to Settings › System › Remote Play › Link Device and type the 8-digit code shown there.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                    label = { Text("Code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPair(pin) }, enabled = pin.length == 8) { Text("Pair") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ManualIdDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PSN account ID") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste either your PSN account ID (12 characters ending in \"=\", as shown by chiaki-ng), " +
                        "or the playstation.net address you land on after signing in with your browser.",
                    fontSize = 13.sp,
                )
                OutlinedTextField(value = text, onValueChange = { text = it.trim() }, singleLine = true)
                if (text.isNotEmpty() && PsnAuth.accountIdFromBase64(text) == null && extractPsnCode(text) == null) {
                    Text("That doesn't look like a valid account ID.", color = RemoteColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
