package com.psremote.remoteplay

import android.util.Log
import com.psremote.BuildConfig

interface RegistCallback {
    fun onRegistResult(success: Boolean, error: String?, registKey: ByteArray?, rpKey: ByteArray?, nickname: String?)
}

interface SessionCallback {
    /** [type] is a chiaki ChiakiEventType value, see [ChiakiNative] EVENT_* constants. */
    fun onSessionEvent(type: Int, arg: Int, text: String?)
}

/** Thin JNI wrapper around chiaki-lib (app/src/main/cpp/psremote-jni.c). */
object ChiakiNative {
    const val EVENT_CONNECTED = 0
    const val EVENT_LOGIN_PIN_REQUEST = 1
    const val EVENT_KEYBOARD_OPEN = 5
    const val EVENT_KEYBOARD_TEXT_CHANGE = 6
    const val EVENT_KEYBOARD_REMOTE_CLOSE = 7
    const val EVENT_QUIT = 9
    /** Our own event (psremote-jni.c): arg 1 = PS5 is showing protected content, 0 = not anymore. */
    const val EVENT_CANT_DISPLAY = 100

    const val QUIT_REASON_STOPPED = 1
    const val QUIT_REASON_REMOTE_SHUTDOWN = 12

    // ChiakiControllerButton bits
    const val BTN_CROSS = 1 shl 0
    const val BTN_MOON = 1 shl 1
    const val BTN_BOX = 1 shl 2
    const val BTN_PYRAMID = 1 shl 3
    const val BTN_DPAD_LEFT = 1 shl 4
    const val BTN_DPAD_RIGHT = 1 shl 5
    const val BTN_DPAD_UP = 1 shl 6
    const val BTN_DPAD_DOWN = 1 shl 7
    const val BTN_L1 = 1 shl 8
    const val BTN_R1 = 1 shl 9
    const val BTN_L3 = 1 shl 10
    const val BTN_R3 = 1 shl 11
    const val BTN_OPTIONS = 1 shl 12
    const val BTN_SHARE = 1 shl 13
    const val BTN_TOUCHPAD = 1 shl 14
    const val BTN_PS = 1 shl 15
    const val BTN_L2 = 1 shl 16
    const val BTN_R2 = 1 shl 17

    /** False when this build doesn't include the native engine (see README) or it failed to load. */
    val available: Boolean by lazy {
        if (!BuildConfig.REMOTE_PLAY_NATIVE) return@lazy false
        try {
            System.loadLibrary("psremote")
            val err = nativeInit()
            if (err != null) Log.e("PSRemote", "chiaki_lib_init failed: $err")
            err == null
        } catch (t: Throwable) {
            Log.e("PSRemote", "Remote Play engine failed to load", t)
            false
        }
    }

    private external fun nativeInit(): String?

    external fun registStart(host: String, psnAccountId: ByteArray, pin: Int, broadcast: Boolean, callback: RegistCallback): Long
    external fun registStop(handle: Long)
    external fun registFree(handle: Long)

    external fun sessionCreate(host: String, registKey: ByteArray, morning: ByteArray, psnAccountId: ByteArray, callback: SessionCallback): Long
    external fun sessionStart(handle: Long): String?
    external fun sessionStop(handle: Long)
    external fun sessionFree(handle: Long, started: Boolean)
    /** [touches]: (id, x, y) per touchpad finger, id -1 = finger up; x 0..1919, y 0..1079. */
    external fun sessionSetControllerState(
        handle: Long, buttons: Int, l2: Int, r2: Int,
        leftX: Int, leftY: Int, rightX: Int, rightY: Int, touches: IntArray,
    )
    external fun sessionSetLoginPin(handle: Long, pin: String)
    external fun sessionKeyboardSetText(handle: Long, text: String)
    external fun sessionKeyboardAccept(handle: Long)
    external fun sessionKeyboardReject(handle: Long)
    external fun sessionGoHome(handle: Long)
    external fun sessionGotoBed(handle: Long)
}
