package com.psremote.core

/**
 * Logical buttons the UI can send. Each connection method maps these to whatever the PS5
 * understands over that link (e.g. controller bits for Remote Play).
 */
enum class RemoteButton {
    UP, DOWN, LEFT, RIGHT,
    CROSS, CIRCLE, SQUARE, TRIANGLE,
    L1, R1, L2, R2, L3, R3,
    OPTIONS, CREATE, TOUCHPAD, PS,

    // Media-style actions used by the TV remote layout.
    PLAY_PAUSE, REWIND, FAST_FORWARD,
}
