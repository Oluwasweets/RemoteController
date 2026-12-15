package com.psremote.remoteplay

import com.psremote.data.RegisteredConsole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

object RemotePlayRegistration {

    /**
     * Pairs with a PS5 using the 8-digit code from Settings > System > Remote Play > Link Device.
     * Returns the stored credentials, or throws with a readable message.
     */
    suspend fun register(host: String, hostId: String, fallbackName: String, accountId: ByteArray, pin: Int): RegisteredConsole {
        check(ChiakiNative.available) { "The Remote Play engine is not included in this build" }
        var handle = 0L
        val result = suspendCancellableCoroutine { cont ->
            val cb = object : RegistCallback {
                override fun onRegistResult(success: Boolean, error: String?, registKey: ByteArray?, rpKey: ByteArray?, nickname: String?) {
                    val r = if (success && registKey != null && rpKey != null) {
                        Result.success(
                            RegisteredConsole(
                                hostId = hostId,
                                nickname = nickname?.trim()?.ifEmpty { null } ?: fallbackName,
                                host = host,
                                registKey = registKey,
                                rpKey = rpKey,
                            )
                        )
                    } else {
                        Result.failure(IllegalStateException(
                            (error ?: "Registration failed") +
                                ". Check the code is current (it changes every 5 minutes) and that you're signed in to the PSN account used on the PS5."
                        ))
                    }
                    if (cont.isActive) cont.resume(r)
                }
            }
            handle = ChiakiNative.registStart(host, accountId, pin, false, cb)
            if (handle == 0L) cont.resume(Result.failure(IllegalStateException("Could not start registration")))
            cont.invokeOnCancellation { if (handle != 0L) ChiakiNative.registStop(handle) }
        }
        if (handle != 0L) withContext(Dispatchers.IO) { ChiakiNative.registFree(handle) }
        return result.getOrThrow()
    }
}
