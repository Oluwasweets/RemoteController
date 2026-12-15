package com.psremote.core

import kotlinx.coroutines.flow.StateFlow

enum class TransportKind(val label: String) {
    REMOTE_PLAY("Wi-Fi (Remote Play)"),
}

sealed interface LinkState {
    data object Disconnected : LinkState
    data class Connecting(val message: String) : LinkState
    data object Connected : LinkState
    data class Failed(val message: String) : LinkState
}

/**
 * One way of getting button presses to the PS5. New connection methods implement this
 * interface; the UI only talks to [RemoteTransport] and never to a specific protocol.
 */
interface RemoteTransport {
    val kind: TransportKind
    val state: StateFlow<LinkState>

    /** Buttons this link can actually deliver; the UI disables the rest. */
    val supportedButtons: Set<RemoteButton>

    /** Whether [sendText] does anything useful on this link. */
    val supportsText: Boolean

    /** Whether [restMode] can put the console to sleep. */
    val supportsRestMode: Boolean

    /** Whether [stick] and [touch] reach the console. */
    val supportsAnalog: Boolean get() = false

    fun press(button: RemoteButton)
    fun release(button: RemoteButton)

    /** Analog stick position, x and y in -1..1 (y down is positive). */
    fun stick(right: Boolean, x: Float, y: Float) {}

    /** Touchpad finger [slot] (0 or 1) at x, y in 0..1; [down] false lifts it. */
    fun touch(slot: Int, x: Float, y: Float, down: Boolean) {}
    fun sendText(text: String)
    fun restMode()
    fun disconnect()
}
