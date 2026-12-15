package com.psremote.remoteplay

import com.psremote.core.LinkState
import com.psremote.core.RemoteButton
import com.psremote.core.RemoteTransport
import com.psremote.core.TransportKind
import com.psremote.data.RegisteredConsole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Controller-only PS5 Remote Play session. Audio and video are switched off in the protocol,
 * so the TV keeps showing the PS5 as normal and only button input travels over Wi-Fi.
 */
class RemotePlayTransport(
    private val console: RegisteredConsole,
    private val accountId: ByteArray,
    private val scope: CoroutineScope,
) : RemoteTransport, SessionCallback {

    override val kind = TransportKind.REMOTE_PLAY
    override val supportedButtons: Set<RemoteButton> = RemoteButton.entries.toSet()
    override val supportsText = true
    override val supportsRestMode = true

    private val _state = MutableStateFlow<LinkState>(LinkState.Disconnected)
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    /** Non-null while the PS5's own on-screen keyboard is open; holds its current text. */
    private val _psKeyboard = MutableStateFlow<String?>(null)
    val psKeyboard: StateFlow<String?> = _psKeyboard.asStateFlow()

    /** Non-null when the PS5 asks for the user's login passcode; true = previous one was wrong. */
    private val _pinRequest = MutableStateFlow<Boolean?>(null)
    val pinRequest: StateFlow<Boolean?> = _pinRequest.asStateFlow()

    /** True while the PS5 says it's showing content that may not be streamed (e.g. Netflix). */
    private val _protectedContent = MutableStateFlow(false)
    val protectedContent: StateFlow<Boolean> = _protectedContent.asStateFlow()

    private var handle = 0L
    private var started = false
    private val freed = AtomicBoolean(false)
    private var buttons = 0
    private val lock = Any()

    fun connect() {
        _state.value = LinkState.Connecting("Connecting to ${console.nickname}…")
        handle = ChiakiNative.sessionCreate(console.host, console.registKey, console.rpKey, accountId, this)
        if (handle == 0L) {
            _state.value = LinkState.Failed("Could not create Remote Play session")
            return
        }
        started = true // set first: a QUIT event can arrive before sessionStart returns
        val err = ChiakiNative.sessionStart(handle)
        if (err != null) {
            started = false
            _state.value = LinkState.Failed("Could not start session: $err")
            freeSession(started = false)
        }
    }

    override fun onSessionEvent(type: Int, arg: Int, text: String?) {
        when (type) {
            ChiakiNative.EVENT_CONNECTED -> _state.value = LinkState.Connected
            ChiakiNative.EVENT_LOGIN_PIN_REQUEST -> _pinRequest.value = arg != 0
            ChiakiNative.EVENT_KEYBOARD_OPEN, ChiakiNative.EVENT_KEYBOARD_TEXT_CHANGE -> _psKeyboard.value = text.orEmpty()
            ChiakiNative.EVENT_KEYBOARD_REMOTE_CLOSE -> _psKeyboard.value = null
            ChiakiNative.EVENT_CANT_DISPLAY -> {
                _protectedContent.value = arg != 0
                android.util.Log.i("PSRemote", "PS5 protected content: ${arg != 0}")
            }
            ChiakiNative.EVENT_QUIT -> {
                _psKeyboard.value = null
                _pinRequest.value = null
                val normal = arg == ChiakiNative.QUIT_REASON_STOPPED || arg == ChiakiNative.QUIT_REASON_REMOTE_SHUTDOWN
                _state.value = if (normal) LinkState.Disconnected else LinkState.Failed(text ?: "Disconnected")
                // Freeing joins the session thread, so it must not happen on this (session) thread.
                scope.launch(Dispatchers.IO) { freeSession(started) }
            }
        }
    }

    fun submitLoginPin(pin: String) {
        _pinRequest.value = null
        if (handle != 0L && !freed.get()) ChiakiNative.sessionSetLoginPin(handle, pin)
    }

    override val supportsAnalog = true

    override fun press(button: RemoteButton) = update { buttons = buttons or mask(button) }
    override fun release(button: RemoteButton) = update { buttons = buttons and mask(button).inv() }

    override fun stick(right: Boolean, x: Float, y: Float) = update {
        val sx = (x.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
        val sy = (y.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
        if (right) { rightX = sx; rightY = sy } else { leftX = sx; leftY = sy }
    }

    override fun touch(slot: Int, x: Float, y: Float, down: Boolean) = update {
        if (slot !in 0..1) return@update
        val base = slot * 3
        if (!down) {
            touches[base] = -1
            return@update
        }
        if (touches[base] < 0) {
            // A new finger gets a fresh id (7 bits, like the DualSense).
            touches[base] = nextTouchId
            nextTouchId = (nextTouchId + 1) and 0x7f
        }
        touches[base + 1] = (x.coerceIn(0f, 1f) * TOUCHPAD_MAX_X).toInt()
        touches[base + 2] = (y.coerceIn(0f, 1f) * TOUCHPAD_MAX_Y).toInt()
    }

    private var leftX = 0
    private var leftY = 0
    private var rightX = 0
    private var rightY = 0
    private val touches = intArrayOf(-1, 0, 0, -1, 0, 0)
    private var nextTouchId = 0

    private inline fun update(change: () -> Unit) {
        synchronized(lock) {
            if (handle == 0L || freed.get()) return
            change()
            val l2 = if (buttons and ChiakiNative.BTN_L2 != 0) 255 else 0
            val r2 = if (buttons and ChiakiNative.BTN_R2 != 0) 255 else 0
            ChiakiNative.sessionSetControllerState(handle, buttons, l2, r2, leftX, leftY, rightX, rightY, touches.copyOf())
        }
    }

    /**
     * Text goes to the PS5's own on-screen keyboard (system keyboard, e.g. PS Store / browser search).
     * Apps that draw their own keyboard (Netflix, YouTube) ignore this; there the user picks letters with the arrows.
     */
    override fun sendText(text: String) {
        if (handle == 0L || freed.get()) return
        ChiakiNative.sessionKeyboardSetText(handle, text)
    }

    fun submitText() {
        if (handle != 0L && !freed.get()) ChiakiNative.sessionKeyboardAccept(handle)
    }

    fun goHome() {
        if (handle != 0L && !freed.get()) ChiakiNative.sessionGoHome(handle)
    }

    override fun restMode() {
        if (handle != 0L && !freed.get()) ChiakiNative.sessionGotoBed(handle)
    }

    override fun disconnect() {
        if (handle == 0L || freed.get()) return
        ChiakiNative.sessionStop(handle)
        // The QUIT event that follows frees the session.
    }

    private fun freeSession(started: Boolean) {
        if (handle == 0L || !freed.compareAndSet(false, true)) return
        ChiakiNative.sessionFree(handle, started)
    }

    private companion object {
        const val TOUCHPAD_MAX_X = 1919f
        const val TOUCHPAD_MAX_Y = 1079f
    }

    private fun mask(b: RemoteButton): Int = when (b) {
        RemoteButton.UP -> ChiakiNative.BTN_DPAD_UP
        RemoteButton.DOWN -> ChiakiNative.BTN_DPAD_DOWN
        RemoteButton.LEFT, RemoteButton.REWIND -> ChiakiNative.BTN_DPAD_LEFT
        RemoteButton.RIGHT, RemoteButton.FAST_FORWARD -> ChiakiNative.BTN_DPAD_RIGHT
        RemoteButton.CROSS, RemoteButton.PLAY_PAUSE -> ChiakiNative.BTN_CROSS
        RemoteButton.CIRCLE -> ChiakiNative.BTN_MOON
        RemoteButton.SQUARE -> ChiakiNative.BTN_BOX
        RemoteButton.TRIANGLE -> ChiakiNative.BTN_PYRAMID
        RemoteButton.L1 -> ChiakiNative.BTN_L1
        RemoteButton.R1 -> ChiakiNative.BTN_R1
        RemoteButton.L2 -> ChiakiNative.BTN_L2
        RemoteButton.R2 -> ChiakiNative.BTN_R2
        RemoteButton.L3 -> ChiakiNative.BTN_L3
        RemoteButton.R3 -> ChiakiNative.BTN_R3
        RemoteButton.OPTIONS -> ChiakiNative.BTN_OPTIONS
        RemoteButton.CREATE -> ChiakiNative.BTN_SHARE
        RemoteButton.TOUCHPAD -> ChiakiNative.BTN_TOUCHPAD
        RemoteButton.PS -> ChiakiNative.BTN_PS
    }
}
