package com.psremote.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** A PS5 that has been paired for Remote Play (Settings > System > Remote Play > Link Device). */
data class RegisteredConsole(
    val hostId: String,
    val nickname: String,
    val host: String,
    /** rp_regist_key: 16 bytes, an ASCII hex string padded with zeros. */
    val registKey: ByteArray,
    /** rp_key ("morning"): 16 bytes. */
    val rpKey: ByteArray,
) {
    /** Credential used in the Wake-on-LAN style WAKEUP packet: the regist key parsed as hex. */
    val wakeCredential: ULong
        get() = registKey.takeWhile { it != 0.toByte() }
            .toByteArray().toString(Charsets.US_ASCII).toULongOrNull(16) ?: 0uL

    override fun equals(other: Any?) = other is RegisteredConsole && other.hostId == hostId && other.host == host
    override fun hashCode() = hostId.hashCode() * 31 + host.hashCode()
}

/**
 * Small persistent store. Everything stays on the phone; the PSN password is never stored.
 * This holds the numeric account ID that Remote Play pairing needs; the PSN refresh token for
 * "What's playing" is kept separately, encrypted (see SecureStore).
 */
class ConsoleStore(context: Context) {
    private val prefs = context.getSharedPreferences("psremote", Context.MODE_PRIVATE)

    var psnAccountId: ByteArray?
        get() = prefs.getString(KEY_ACCOUNT_ID, null)?.let { decode(it) }?.takeIf { it.size == 8 }
        set(value) = prefs.edit().apply {
            if (value == null) remove(KEY_ACCOUNT_ID) else putString(KEY_ACCOUNT_ID, encode(value))
        }.apply()

    var psnOnlineName: String?
        get() = prefs.getString(KEY_ONLINE_NAME, null)
        set(value) = prefs.edit().putString(KEY_ONLINE_NAME, value).apply()

    var lastTransport: String?
        get() = prefs.getString(KEY_LAST_TRANSPORT, null)
        set(value) = prefs.edit().putString(KEY_LAST_TRANSPORT, value).apply()

    var lastTab: Int
        get() = prefs.getInt(KEY_LAST_TAB, 1)
        set(value) = prefs.edit().putInt(KEY_LAST_TAB, value).apply()

    /** hostId of the console last connected over Wi-Fi, for auto-connect. */
    var lastConsoleId: String?
        get() = prefs.getString("last_console", null)
        set(value) = prefs.edit().putString("last_console", value).apply()

    fun consoles(): List<RegisteredConsole> {
        val json = prefs.getString(KEY_CONSOLES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                RegisteredConsole(
                    hostId = o.getString("hostId"),
                    nickname = o.getString("nickname"),
                    host = o.getString("host"),
                    registKey = decode(o.getString("registKey")),
                    rpKey = decode(o.getString("rpKey")),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(console: RegisteredConsole) {
        val others = consoles().filterNot { it.hostId == console.hostId || it.host == console.host }
        write(others + console)
    }

    fun updateHost(hostId: String, host: String) {
        val list = consoles()
        if (list.none { it.hostId == hostId && it.host != host }) return
        write(list.map { if (it.hostId == hostId) it.copy(host = host) else it })
    }

    fun remove(console: RegisteredConsole) = write(consoles().filterNot { it == console })

    private fun write(list: List<RegisteredConsole>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("hostId", it.hostId)
                put("nickname", it.nickname)
                put("host", it.host)
                put("registKey", encode(it.registKey))
                put("rpKey", encode(it.rpKey))
            })
        }
        prefs.edit().putString(KEY_CONSOLES, arr.toString()).apply()
    }

    companion object {
        private const val KEY_ACCOUNT_ID = "psn_account_id"
        private const val KEY_ONLINE_NAME = "psn_online_name"
        private const val KEY_CONSOLES = "consoles"
        private const val KEY_LAST_TRANSPORT = "last_transport"
        private const val KEY_LAST_TAB = "last_tab"

        fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
        fun decode(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
    }
}
