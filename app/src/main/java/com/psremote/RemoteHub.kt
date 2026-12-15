package com.psremote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.core.RemoteTransport
import com.psremote.core.TransportKind
import android.util.Log
import com.psremote.data.ConsoleStore
import com.psremote.data.RegisteredConsole
import com.psremote.data.SecureStore
import com.psremote.data.SettingsStore
import com.psremote.widget.QuickTiles
import com.psremote.widget.RemoteWidget
import kotlinx.coroutines.flow.combine
import com.psremote.discovery.DiscoveredConsole
import com.psremote.discovery.PsDiscovery
import com.psremote.psn.PsnAuth
import com.psremote.remoteplay.ChiakiNative
import com.psremote.remoteplay.RemotePlayRegistration
import com.psremote.remoteplay.RemotePlayTransport
import com.psremote.service.RemoteService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * App-wide connection manager. It lives as long as the process (kept alive by [RemoteService]
 * while a connection is active), so leaving the app or locking the phone doesn't drop the PS5.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteHub(private val app: Application) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = ConsoleStore(app)
    val settings = SettingsStore(app)
    private val secure = SecureStore(app)
    private val discovery = PsDiscovery(app)

    val remotePlayAvailable: Boolean get() = ChiakiNative.available

    private val _transport = MutableStateFlow<RemoteTransport?>(null)
    val transport: StateFlow<RemoteTransport?> = _transport.asStateFlow()

    val linkState: StateFlow<LinkState> = _transport
        .flatMapLatest { it?.state ?: flowOf(LinkState.Disconnected) }
        .stateIn(scope, SharingStarted.Eagerly, LinkState.Disconnected)

    val psKeyboard: StateFlow<String?> = _transport
        .flatMapLatest { (it as? RemotePlayTransport)?.psKeyboard ?: flowOf(null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val pinRequest: StateFlow<Boolean?> = _transport
        .flatMapLatest { (it as? RemotePlayTransport)?.pinRequest ?: flowOf(null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val protectedContent: StateFlow<Boolean> = _transport
        .flatMapLatest { (it as? RemotePlayTransport)?.protectedContent ?: flowOf(false) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _consoles = MutableStateFlow(store.consoles())
    val consoles: StateFlow<List<RegisteredConsole>> = _consoles.asStateFlow()

    private val _discovered = MutableStateFlow<List<DiscoveredConsole>>(emptyList())
    val discovered: StateFlow<List<DiscoveredConsole>> = _discovered.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _accountId = MutableStateFlow(store.psnAccountId)
    val accountId: StateFlow<ByteArray?> = _accountId.asStateFlow()
    val onlineName: String? get() = store.psnOnlineName

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun messageShown() { _message.value = null }
    fun showMessage(text: String) { _message.value = text }

    /** Name of what we're connected / connecting to, for the notification. */
    val targetName = MutableStateFlow<String?>(null)

    /** The app or game running on the PS5, when known (see [pollNowPlaying]). */
    private val _nowPlaying = MutableStateFlow<String?>(null)
    val nowPlaying: StateFlow<String?> = _nowPlaying.asStateFlow()

    /** Whether a PSN token for "What's playing" is saved, and the last problem using it. */
    private val _presenceToken = MutableStateFlow(secure.get(KEY_REFRESH) != null)
    val presenceToken: StateFlow<Boolean> = _presenceToken.asStateFlow()
    private val _presenceProblem = MutableStateFlow<String?>(null)
    val presenceProblem: StateFlow<String?> = _presenceProblem.asStateFlow()
    private var accessToken: PsnAuth.Token? = null
    private var presenceRejected = false

    init {
        // Keep the home-screen widget and Quick Settings tiles in step with the connection.
        scope.launch {
            combine(linkState, targetName) { s, n -> s to n }.collect { (s, n) ->
                RemoteWidget.update(app, s, n ?: _consoles.value.firstOrNull()?.nickname)
                QuickTiles.refresh(app)
            }
        }
    }

    private var connectJob: Job? = null
    private var watchJob: Job? = null
    private var pollJob: Job? = null
    /** True while the user wants to stay connected; cleared by an explicit disconnect. */
    private var wantConnected = false
    private var retries = 0
    private var wifiLock: WifiManager.WifiLock? = null

    // ---------------------------------------------------------------- auto-connect

    /** Called when the app opens: reconnect to whatever was used last, if not already connected. */
    fun autoConnect() {
        val current = linkState.value
        if (_transport.value != null && (current is LinkState.Connected || current is LinkState.Connecting)) return
        if (connectJob?.isActive == true) return
        // Wi-Fi (Remote Play) is the only connection method; reconnect to the last-used paired PS5.
        val consoles = _consoles.value
        val console = consoles.firstOrNull { it.hostId == store.lastConsoleId } ?: consoles.firstOrNull() ?: return
        if (_accountId.value != null && remotePlayAvailable) connectRemotePlay(console, auto = true)
    }

    /** Reconnects after an unexpected drop, waiting a little longer each time. */
    private fun watch(t: RemoteTransport) {
        watchJob?.cancel()
        watchJob = scope.launch {
            var seenActive = false // a new transport starts out Disconnected; ignore that
            t.state.collect { s ->
                when (s) {
                    is LinkState.Connecting -> seenActive = true
                    is LinkState.Connected -> { seenActive = true; retries = 0 }
                    is LinkState.Failed -> if (wantConnected && t is RemotePlayTransport && _transport.value === t) {
                        val wait = RETRY_DELAYS_MS.getOrNull(retries) ?: run {
                            _message.value = "Lost connection to the PS5. Tap Connect to try again."
                            wantConnected = false
                            return@collect
                        }
                        retries++
                        delay(wait)
                        if (wantConnected && _transport.value === t) {
                            val console = _consoles.value.firstOrNull { it.hostId == store.lastConsoleId }
                            if (console != null) connectRemotePlay(console, auto = true)
                        }
                    }
                    // Remote Play ends normally when the PS5 goes to rest mode: don't keep waking it.
                    LinkState.Disconnected -> if (seenActive && t is RemotePlayTransport && _transport.value === t) {
                        wantConnected = false
                        clearTransport()
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- discovery

    fun search(extraHost: String? = null) {
        if (_searching.value) return
        scope.launch {
            _searching.value = true
            try {
                val extra = (_consoles.value.map { it.host } + listOfNotNull(extraHost?.trim()?.ifEmpty { null })).toSet()
                val found = discovery.search(extra).filter { it.hostType.contains("PS5", ignoreCase = true) }
                _discovered.value = found
                found.forEach { d -> if (d.hostId.isNotEmpty()) store.updateHost(d.hostId, d.host) }
                _consoles.value = store.consoles()
                if (found.isEmpty()) {
                    _message.value = if (extraHost != null) "No PS5 answered at $extraHost" else
                        "No PS5 found. Make sure the phone is on the same Wi-Fi as the PS5."
                }
            } catch (e: Exception) {
                _message.value = "Search failed: ${e.message}"
            } finally {
                _searching.value = false
            }
        }
    }

    fun wake(console: RegisteredConsole) {
        scope.launch {
            runCatching { discovery.wake(console.host, console.wakeCredential) }
                .onSuccess { _message.value = "Wake-up sent to ${console.nickname}" }
                .onFailure { _message.value = "Couldn't send wake-up: ${it.message}" }
        }
    }

    // ---------------------------------------------------------------- PSN account

    fun completePsnSignIn(code: String) {
        scope.launch {
            _busy.value = "Getting your PSN account ID…"
            try {
                val account = PsnAuth.accountFromCode(code)
                store.psnAccountId = account.accountId
                store.psnOnlineName = account.onlineName
                _accountId.value = account.accountId
                secure.put(KEY_REFRESH, account.refreshToken)
                accessToken = null
                presenceRejected = false
                _presenceProblem.value = null
                _presenceToken.value = account.refreshToken != null
                _message.value = "Signed in" + (account.onlineName?.let { " as $it" } ?: "")
            } catch (e: Exception) {
                _message.value = "Sign-in failed: ${e.message}"
            } finally {
                _busy.value = null
            }
        }
    }

    fun setAccountIdManually(base64: String): Boolean {
        val id = PsnAuth.accountIdFromBase64(base64) ?: return false
        store.psnAccountId = id
        store.psnOnlineName = null
        _accountId.value = id
        return true
    }

    fun signOut() {
        store.psnAccountId = null
        store.psnOnlineName = null
        _accountId.value = null
        forgetPresenceToken()
    }

    /** Deletes the saved PSN token ("What's playing" then only uses the local network). */
    fun forgetPresenceToken() {
        secure.put(KEY_REFRESH, null)
        accessToken = null
        _presenceToken.value = false
        _presenceProblem.value = null
    }

    // ---------------------------------------------------------------- what's playing

    private var foreground = false

    /**
     * Called by the activity. What's playing is checked while the app is on screen or a PS5 is
     * connected (the notification shows it too), and not at all otherwise.
     */
    fun setForeground(value: Boolean) {
        foreground = value
        // Coming to the front checks straight away instead of waiting for the next round.
        if (value) pollJob?.cancel()
        if (pollJob?.isActive != true) pollJob = scope.launch { pollNowPlaying() }
    }

    private suspend fun pollNowPlaying() {
        while (true) {
            if (!foreground && !isConnected) {
                _nowPlaying.value = null
                delay(5_000)
                continue
            }
            _nowPlaying.value = if (settings.value.showNowPlaying) {
                runCatching { findNowPlaying() }.onFailure { Log.w("PSRemote", "now playing", it) }.getOrNull()
            } else null
            delay(if (isConnected) 20_000 else 45_000)
        }
    }

    private suspend fun findNowPlaying(): String? {
        val console = _consoles.value.firstOrNull { it.hostId == store.lastConsoleId } ?: _consoles.value.firstOrNull() ?: return null
        // A PS5 in rest mode isn't playing anything. (PS5s don't report the running app on the
        // local network the way PS4s do, so the title itself comes from PSN below.)
        val info = discovery.search(listOf(console.host), 900).firstOrNull { it.hostId == console.hostId }
        if (info != null && !info.awake) return null
        info?.runningApp?.let { return it }
        // PSN presence for the signed-in account.
        val refresh = secure.get(KEY_REFRESH) ?: return null
        val account = _accountId.value ?: return null
        if (presenceRejected) return null
        val token = accessToken?.takeIf { it.expiresAtMs > System.currentTimeMillis() + 60_000 } ?: try {
            PsnAuth.refresh(refresh).also { t ->
                accessToken = t
                t.refresh?.let { if (it != refresh) secure.put(KEY_REFRESH, it) }
            }
        } catch (e: PsnAuth.PsnHttpException) {
            if (e.code in 400..401) {
                forgetPresenceToken()
                _presenceProblem.value = "Your PSN sign-in expired. Sign in again to see what's playing."
            }
            return null
        }
        return try {
            val p = PsnAuth.presence(token.access, account)
            _presenceProblem.value = null
            p.titleName?.takeIf { p.online }
        } catch (e: PsnAuth.PsnHttpException) {
            if (e.code == 401) accessToken = null
            if (e.code == 403) {
                presenceRejected = true
                _presenceProblem.value = "PSN didn't allow reading your status with this sign-in."
            }
            null
        }
    }

    // ---------------------------------------------------------------- Remote Play

    fun register(target: DiscoveredConsole, pin: String) {
        val account = _accountId.value ?: run { _message.value = "Sign in to PSN first"; return }
        val digits = pin.filter { it.isDigit() }
        if (digits.length != 8) {
            _message.value = "Enter the 8-digit code shown on the PS5"
            return
        }
        if (!target.awake) {
            _message.value = "Turn the PS5 on fully (not rest mode) to pair it"
            return
        }
        scope.launch {
            _busy.value = "Pairing with ${target.name}…"
            try {
                val console = RemotePlayRegistration.register(target.host, target.hostId, target.name, account, digits.toInt())
                store.save(console)
                _consoles.value = store.consoles()
                _message.value = "Paired with ${console.nickname}"
            } catch (e: Exception) {
                _message.value = e.message ?: "Pairing failed"
            } finally {
                _busy.value = null
            }
        }
    }

    fun removeConsole(console: RegisteredConsole) {
        store.remove(console)
        _consoles.value = store.consoles()
    }

    fun connectRemotePlay(console: RegisteredConsole, auto: Boolean = false) {
        val account = _accountId.value ?: run { _message.value = "Sign in to PSN first"; return }
        connectJob?.cancel()
        connectJob = scope.launch {
            if (!auto) retries = 0
            closeTransport()
            wantConnected = true
            store.lastTransport = TransportKind.REMOTE_PLAY.name
            store.lastConsoleId = console.hostId
            targetName.value = console.nickname
            _busy.value = "Looking for ${console.nickname}…"
            try {
                var info = discovery.search(listOf(console.host), 1500).firstOrNull { it.hostId == console.hostId || it.host == console.host }
                if (info != null && info.host != console.host) store.updateHost(console.hostId, info.host)
                val host = info?.host ?: console.host
                if (info == null || !info.awake) {
                    _busy.value = "Waking ${console.nickname}…"
                    discovery.wake(host, console.wakeCredential)
                    val deadline = System.currentTimeMillis() + 45_000
                    while (System.currentTimeMillis() < deadline) {
                        delay(2500)
                        info = discovery.search(listOf(host), 1200).firstOrNull { it.hostId == console.hostId || it.host == host }
                        if (info?.awake == true) break
                    }
                    if (info?.awake != true) {
                        _message.value = "${console.nickname} didn't wake up. Check its Rest Mode network settings."
                        wantConnected = false
                        return@launch
                    }
                    delay(3000) // give Remote Play a moment to come up after waking
                }
                _consoles.value = store.consoles()
                val t = RemotePlayTransport(console.copy(host = info?.host ?: host), account, scope)
                setTransport(t)
                t.connect()
            } catch (e: Exception) {
                _message.value = "Couldn't connect: ${e.message}"
            } finally {
                _busy.value = null
            }
        }
    }

    fun submitLoginPin(pin: String) = (_transport.value as? RemotePlayTransport)?.submitLoginPin(pin)

    // ---------------------------------------------------------------- input

    fun press(b: RemoteButton) = _transport.value?.press(b)
    fun release(b: RemoteButton) = _transport.value?.release(b)
    fun stick(right: Boolean, x: Float, y: Float) = _transport.value?.stick(right, x, y)
    fun touch(slot: Int, x: Float, y: Float, down: Boolean) = _transport.value?.touch(slot, x, y, down)

    val isConnected: Boolean get() = _transport.value != null && linkState.value is LinkState.Connected

    /**
     * A quick press and release, for the notification, widget, tiles and volume keys.
     * When not connected it starts connecting instead and returns false.
     */
    fun tap(b: RemoteButton): Boolean {
        if (!isConnected) {
            autoConnect()
            return false
        }
        press(b)
        scope.launch {
            delay(80)
            release(b)
        }
        return true
    }

    /** Live typing from the phone keyboard: sends only what changed. */
    fun typeChange(old: String, new: String) {
        when (val t = _transport.value ?: return) {
            // Replaces the text in the PS5's on-screen keyboard (ignored by the PS5 when none is open).
            is RemotePlayTransport -> t.sendText(new)
            else -> {
                val common = old.commonPrefixWith(new).length
                t.sendText("\b".repeat(old.length - common) + new.substring(common))
            }
        }
    }

    fun typeEnter() {
        when (val t = _transport.value) {
            is RemotePlayTransport -> t.submitText()
            null -> Unit
            else -> t.sendText("\n")
        }
    }

    fun typeBackspace() {
        val t = _transport.value ?: return
        if (t !is RemotePlayTransport) t.sendText("\b")
    }

    fun restMode() = _transport.value?.restMode()

    /** Explicit user disconnect: stops auto-reconnect and the background service. */
    fun disconnect() {
        wantConnected = false
        connectJob?.cancel()
        closeTransport()
    }

    // ---------------------------------------------------------------- plumbing

    private fun setTransport(t: RemoteTransport) {
        _transport.value = t
        watch(t)
        if (t is RemotePlayTransport) acquireWifiLock()
        RemoteService.start(app)
    }

    private fun closeTransport() {
        watchJob?.cancel()
        _transport.value?.disconnect()
        clearTransport()
    }

    private fun clearTransport() {
        _transport.value = null
        releaseWifiLock()
        RemoteService.stop(app)
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wm = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = wm.createWifiLock(mode, "PSRemote").apply { setReferenceCounted(false); acquire() }
    }

    private fun releaseWifiLock() {
        wifiLock?.takeIf { it.isHeld }?.release()
        wifiLock = null
    }

    companion object {
        private val RETRY_DELAYS_MS = listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L)
        private const val KEY_REFRESH = "psn_refresh"
    }
}

class App : Application() {
    val hub: RemoteHub by lazy { RemoteHub(this) }
}

val Context.hub: RemoteHub get() = (applicationContext as App).hub
