package com.psremote.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psremote.RemoteHub
import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.core.RemoteTransport
import com.psremote.remoteplay.RemotePlayTransport

@Composable
fun RemoteScreen(vm: RemoteHub, snackbar: SnackbarHostState, onOpenConnect: () -> Unit, onOpenSettings: () -> Unit) {
    val transport by vm.transport.collectAsState()
    val link by vm.linkState.collectAsState()
    val psKeyboard by vm.psKeyboard.collectAsState()
    val pinRequest by vm.pinRequest.collectAsState()
    val protectedContent by vm.protectedContent.collectAsState()
    val nowPlaying by vm.nowPlaying.collectAsState()
    val target by vm.targetName.collectAsState()
    val consoles by vm.consoles.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(vm.store.lastTab) }
    var typing by rememberSaveable { mutableStateOf(false) }
    var powerDialog by remember { mutableStateOf(false) }

    // The PS5 opened its own keyboard (Remote Play): bring up the phone keyboard automatically.
    LaunchedEffect(psKeyboard != null) { if (psKeyboard != null) typing = true }

    val sink = remember(transport) {
        object : ButtonSink {
            override fun isSupported(b: RemoteButton) = transport?.supportedButtons?.contains(b) ?: true
            override fun press(b: RemoteButton) = vm.press(b).let { }
            override fun release(b: RemoteButton) = vm.release(b).let { }
            override fun stick(right: Boolean, x: Float, y: Float) = vm.stick(right, x, y).let { }
            override fun touch(slot: Int, x: Float, y: Float, down: Boolean) = vm.touch(slot, x, y, down).let { }
        }
    }

    Scaffold(
        containerColor = RemoteColors.Background,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).statusBarsPadding().navigationBarsPadding().imePadding(),
        ) {
            Header(
                name = target ?: consoles.firstOrNull()?.nickname,
                transport = transport,
                link = link,
                nowPlaying = nowPlaying,
                typing = typing,
                onToggleTyping = { typing = !typing },
                onOpenConnect = onOpenConnect,
                onOpenSettings = onOpenSettings,
            )

            SegmentedSwitch(
                options = listOf(0, 1),
                selected = tab,
                label = { if (it == 0) "Controller" else "TV remote" },
                icon = { if (it == 0) Icons.Rounded.Gamepad else Icons.Rounded.Tv },
                onSelect = { tab = it; vm.store.lastTab = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )

            val banner: Banner? = when {
                transport == null -> Banner.NotConnected
                link is LinkState.Failed -> Banner.Error((link as LinkState.Failed).message)
                link is LinkState.Connected && protectedContent -> Banner.ProtectedContent
                else -> null
            }
            AnimatedContent(
                banner,
                transitionSpec = { (expandVertically() + fadeIn()) togetherWith (shrinkVertically() + fadeOut()) },
                label = "banner",
            ) { b ->
                when (b) {
                    Banner.NotConnected -> NotConnectedBanner(onOpenConnect)
                    is Banner.Error -> ErrorBanner(b.message, onOpenConnect)
                    Banner.ProtectedContent -> Text(
                        "A video app is open on the PS5. It blocks Remote Play video only — the remote still works.",
                        fontSize = 12.sp, color = RemoteColors.Muted, lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                    null -> Spacer(Modifier.fillMaxWidth())
                }
            }

            AnimatedContent(
                targetState = tab,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(260)) { it / 5 * dir } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(260)) { -it / 5 * dir } + fadeOut(tween(150)))
                },
                label = "tab",
            ) { current ->
                if (current == 0) ControllerPad(sink) else TvRemotePad(sink, onPower = { powerDialog = true })
            }

            AnimatedVisibility(
                typing,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                TypingBar(vm = vm, transport = transport, psKeyboardText = psKeyboard, onClose = { typing = false })
            }
        }
    }

    if (powerDialog) {
        PowerDialog(vm, transport, link, onDismiss = { powerDialog = false }, onOpenConnect = onOpenConnect)
    }

    pinRequest?.let { incorrect ->
        LoginPinDialog(incorrect, onSubmit = { vm.submitLoginPin(it) }, onCancel = { vm.disconnect() })
    }
}

/** Console name with a status dot and what's playing; tapping it opens the connection screen. */
@Composable
private fun Header(
    name: String?,
    transport: RemoteTransport?,
    link: LinkState,
    nowPlaying: String?,
    typing: Boolean,
    onToggleTyping: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val connected = transport != null && link is LinkState.Connected
    val dot by animateColorAsState(
        when {
            transport == null -> RemoteColors.Muted
            link is LinkState.Connected -> RemoteColors.Ok
            link is LinkState.Connecting -> RemoteColors.Accent
            link is LinkState.Failed -> RemoteColors.Danger
            else -> RemoteColors.Muted
        },
        label = "dot",
    )
    val subtitle = when {
        transport == null -> "Not connected · tap to connect"
        link is LinkState.Connecting -> (link as LinkState.Connecting).message
        link is LinkState.Failed -> "Connection problem · tap for details"
        connected && nowPlaying != null -> "Playing $nowPlaying"
        connected -> "Connected"
        else -> "Offline"
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = "Connection", onClick = onOpenConnect)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(10.dp))
                Text(
                    name ?: "PS remote",
                    fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = RemoteColors.OnKey,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                Icon(Icons.Rounded.KeyboardArrowRight, null, tint = RemoteColors.Muted, modifier = Modifier.size(20.dp))
            }
            AnimatedContent(subtitle, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "subtitle") { text ->
                Text(
                    text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (connected && nowPlaying != null) RemoteColors.Accent else RemoteColors.Muted,
                    modifier = Modifier.padding(start = 20.dp, top = 2.dp),
                )
            }
        }
        RoundIconButton(Icons.Rounded.Keyboard, "Type with the phone keyboard", active = typing, onClick = onToggleTyping)
        Spacer(Modifier.width(6.dp))
        RoundIconButton(Icons.Rounded.Settings, "Settings", onClick = onOpenSettings)
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) RemoteColors.Accent else RemoteColors.SurfaceHigh, label = "iconBg")
    val fg by animateColorAsState(if (active) RemoteColors.OnAccent else RemoteColors.OnKey, label = "iconFg")
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(bg).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = fg, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun NotConnectedBanner(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(RemoteColors.Surface).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WifiOff, null, tint = RemoteColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text("Not connected to a PS5", Modifier.weight(1f), color = RemoteColors.Muted, fontSize = 14.sp)
        Text("Connect", color = RemoteColors.Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun ErrorBanner(message: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(RemoteColors.Danger.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = RemoteColors.Danger, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(message, Modifier.weight(1f), fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = RemoteColors.OnKey)
        Spacer(Modifier.width(8.dp))
        Text("Fix", color = RemoteColors.Accent, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Phone keyboard → PS5. Characters are sent as you type; ⌫ and ↵ act on the PS5 directly
 * (useful when the phone's text box is already empty). The mic types what you say.
 */
@Composable
private fun TypingBar(vm: RemoteHub, transport: RemoteTransport?, psKeyboardText: String?, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    var value by remember { mutableStateOf(TextFieldValue(psKeyboardText.orEmpty(), TextRange(psKeyboardText.orEmpty().length))) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Mirror the PS5 keyboard's text when it opens or changes on the console side.
    LaunchedEffect(psKeyboardText) {
        if (psKeyboardText != null && psKeyboardText != value.text) {
            value = TextFieldValue(psKeyboardText, TextRange(psKeyboardText.length))
        }
    }

    // Voice typing: the phone's speech recogniser fills the box, which sends it to the PS5.
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        val combined = if (value.text.isBlank()) spoken else value.text.trimEnd() + " " + spoken
        vm.typeChange(value.text, combined)
        value = TextFieldValue(combined, TextRange(combined.length))
    }
    var voiceMissing by remember { mutableStateOf(false) }

    val hint = when {
        voiceMissing -> "This phone has no speech recogniser. Install or enable Google voice typing to use the mic."
        transport == null -> "Connect first, then type or speak here."
        transport is RemotePlayTransport && psKeyboardText == null ->
            "Open a PS5 text box (e.g. search on the home screen or PS Store) and this fills it in. Netflix and YouTube use their own letter grid — pick letters there with the arrows."
        else -> null
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(RemoteColors.Surface)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        hint?.let {
            Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = RemoteColors.Muted, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = { new ->
                    vm.typeChange(value.text, new.text)
                    value = new
                },
                modifier = Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Type here…") },
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = RemoteColors.SurfaceHigh,
                    focusedBorderColor = RemoteColors.Accent,
                    unfocusedContainerColor = RemoteColors.Background,
                    focusedContainerColor = RemoteColors.Background,
                ),
                trailingIcon = {
                    IconButton(onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what to type on the PS5")
                        try {
                            voice.launch(intent)
                            voiceMissing = false
                        } catch (_: ActivityNotFoundException) {
                            voiceMissing = true
                        }
                    }) { Icon(Icons.Rounded.Mic, "Voice typing", tint = RemoteColors.Accent) }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Send, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSend = {
                    vm.typeEnter()
                    value = TextFieldValue("")
                }),
            )
            IconButton(onClick = {
                if (value.text.isNotEmpty()) {
                    val shorter = value.text.dropLast(1)
                    vm.typeChange(value.text, shorter)
                    value = TextFieldValue(shorter, TextRange(shorter.length))
                } else {
                    vm.typeBackspace()
                }
            }) { Icon(Icons.AutoMirrored.Rounded.Backspace, "Backspace", tint = RemoteColors.OnKey) }
            IconButton(onClick = {
                vm.typeEnter()
                value = TextFieldValue("")
            }) { Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, "Enter", tint = RemoteColors.OnKey) }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close keyboard", tint = RemoteColors.Muted) }
        }
    }
}

@Composable
private fun PowerDialog(vm: RemoteHub, transport: RemoteTransport?, link: LinkState, onDismiss: () -> Unit, onOpenConnect: () -> Unit) {
    val consoles by vm.consoles.collectAsState()
    val canRest = transport?.supportsRestMode == true && link is LinkState.Connected
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RemoteColors.Surface,
        title = { Text("Power") },
        text = {
            Text(
                when {
                    canRest -> "Put the PS5 into rest mode?"
                    consoles.isNotEmpty() -> "Turn on ${consoles.first().nickname}? (Needs \"Enable Turning On PS5 from Network\" in Rest Mode settings.)"
                    else -> "Pair the PS5 over Wi-Fi first to turn it on or off from here."
                }
            )
        },
        confirmButton = {
            when {
                canRest -> TextButton(onClick = { vm.restMode(); onDismiss() }) { Text("Rest mode") }
                consoles.isNotEmpty() -> TextButton(onClick = { vm.wake(consoles.first()); onDismiss() }) { Text("Turn on") }
                else -> TextButton(onClick = { onDismiss(); onOpenConnect() }) { Text("Set up Wi-Fi") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LoginPinDialog(incorrect: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {},
        containerColor = RemoteColors.Surface,
        title = { Text("PS5 login passcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (incorrect) "That passcode was wrong. Try again." else "Your PS5 user has a login passcode. Enter it to continue.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(4) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(pin) }, enabled = pin.length == 4) { Text("OK") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

private sealed interface Banner {
    data object NotConnected : Banner
    data class Error(val message: String) : Banner
    data object ProtectedContent : Banner
}
