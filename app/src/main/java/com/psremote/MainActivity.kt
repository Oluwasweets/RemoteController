package com.psremote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.psremote.core.RemoteButton
import com.psremote.data.VolumeKeyAction
import com.psremote.ui.ConnectScreen
import com.psremote.ui.PsRemoteTheme
import com.psremote.ui.PsnLoginScreen
import com.psremote.ui.RemoteColors
import com.psremote.ui.RemoteScreen
import com.psremote.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: RemoteHub get() = hub

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The "stay connected" notification needs this on Android 13+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val settings by vm.settings.settings.collectAsState()
            PsRemoteTheme(settings) {
                var screen by rememberSaveable { mutableStateOf(Screen.Remote) }
                // Where PSN sign-in returns to: the Connect screen or Settings.
                var loginFrom by rememberSaveable { mutableStateOf(Screen.Connect) }
                val snackbar = remember { SnackbarHostState() }
                val message by vm.message.collectAsState()
                LaunchedEffect(message) {
                    message?.let {
                        snackbar.showSnackbar(it)
                        vm.messageShown()
                    }
                }
                BackHandler(enabled = screen != Screen.Remote) {
                    screen = if (screen == Screen.PsnLogin) loginFrom else Screen.Remote
                }
                Box(Modifier.fillMaxSize().background(RemoteColors.Background)) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            // Deeper screens slide in from the right; going back slides them out.
                            val forward = targetState.ordinal > initialState.ordinal
                            val dir = if (forward) 1 else -1
                            (slideInHorizontally(tween(260)) { it / 6 * dir } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(260)) { -it / 6 * dir } + fadeOut(tween(160)))
                        },
                        label = "screen",
                    ) { current ->
                        when (current) {
                            Screen.Remote -> RemoteScreen(
                                vm, snackbar = snackbar,
                                onOpenConnect = { screen = Screen.Connect },
                                onOpenSettings = { screen = Screen.Settings },
                            )
                            Screen.Connect -> ConnectScreen(
                                vm, snackbar,
                                onBack = { screen = Screen.Remote },
                                onPsnSignIn = { loginFrom = Screen.Connect; screen = Screen.PsnLogin },
                            )
                            Screen.Settings -> SettingsScreen(
                                vm, snackbar,
                                onBack = { screen = Screen.Remote },
                                onPsnSignIn = { loginFrom = Screen.Settings; screen = Screen.PsnLogin },
                            )
                            Screen.PsnLogin -> PsnLoginScreen(
                                onCode = { code ->
                                    vm.completePsnSignIn(code)
                                    screen = loginFrom
                                },
                                onClose = { screen = loginFrom },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setForeground(true)
        // Reconnect to the last PS5 / method if we aren't connected (e.g. the last attempt failed).
        vm.autoConnect()
    }

    override fun onStop() {
        vm.setForeground(false)
        super.onStop()
    }

    /**
     * Phone volume buttons as remote keys (Settings › Volume buttons), only while connected so
     * they still change the volume otherwise. Holding a button holds the PS5 key.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val mode = vm.settings.value.volumeKeys
        if (mode != VolumeKeyAction.OFF && vm.isConnected) {
            val button = when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> if (mode == VolumeKeyAction.SKIP) RemoteButton.FAST_FORWARD else RemoteButton.UP
                KeyEvent.KEYCODE_VOLUME_DOWN -> if (mode == VolumeKeyAction.SKIP) RemoteButton.REWIND else RemoteButton.DOWN
                else -> null
            }
            if (button != null) {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) vm.press(button)
                    KeyEvent.ACTION_UP -> vm.release(button)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // Order matters: higher = deeper, for the slide direction.
    private enum class Screen { Remote, Settings, Connect, PsnLogin }
}
