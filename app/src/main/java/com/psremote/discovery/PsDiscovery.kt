package com.psremote.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException

data class DiscoveredConsole(
    val host: String,
    val name: String,
    val hostId: String,
    val hostType: String,
    /** true = on and ready, false = in rest mode. */
    val awake: Boolean,
    val runningApp: String?,
)

/**
 * PlayStation local-network discovery (the same UDP protocol the official apps use).
 * The phone and PS5 just need to be on the same router; nothing about the PS5's own
 * internet connection is changed.
 */
class PsDiscovery(private val context: Context) {

    /** Broadcasts a search (and optionally unicasts to [extraHosts]) and collects replies. */
    suspend fun search(extraHosts: Collection<String> = emptyList(), timeoutMs: Int = 2500): List<DiscoveredConsole> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, DiscoveredConsole>()
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 300
                val payload = SRCH.toByteArray(Charsets.US_ASCII)
                val targets = (broadcastAddresses() + extraHosts.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() })
                    .distinct()
                val deadline = System.currentTimeMillis() + timeoutMs
                var nextSend = 0L
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    if (System.currentTimeMillis() >= nextSend) {
                        targets.forEach { addr -> runCatching { socket.send(DatagramPacket(payload, payload.size, addr, PORT_PS5)) } }
                        nextSend = System.currentTimeMillis() + 800
                    }
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val host = packet.address.hostAddress ?: continue
                    parse(host, String(packet.data, 0, packet.length, Charsets.UTF_8))?.let { found[it.hostId.ifEmpty { host }] = it }
                }
            }
            found.values.toList()
        }

    /** Asks a console in rest mode to turn on. Requires "Enable Turning On PS5 from Network". */
    suspend fun wake(host: String, credential: ULong) = withContext(Dispatchers.IO) {
        val msg = "WAKEUP * HTTP/1.1\n" +
            "client-type:vr\n" +
            "auth-type:R\n" +
            "model:w\n" +
            "app-type:r\n" +
            "user-credential:$credential\n" +
            "device-discovery-protocol-version:$PROTOCOL_VERSION\n"
        val bytes = msg.toByteArray(Charsets.US_ASCII)
        DatagramSocket().use { s ->
            s.broadcast = true
            repeat(3) { s.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), PORT_PS5)) }
        }
    }

    private fun parse(host: String, text: String): DiscoveredConsole? {
        val lines = text.split('\n').map { it.trimEnd('\r') }
        val status = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: return null
        val headers = lines.drop(1).mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()
        val type = headers["host-type"] ?: return null
        return DiscoveredConsole(
            host = host,
            name = headers["host-name"] ?: type,
            hostId = headers["host-id"] ?: "",
            hostType = type,
            awake = status == 200,
            runningApp = headers["running-app-name"]?.trim()?.ifEmpty { null },
        )
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val result = mutableListOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return result
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val props = cm.getLinkProperties(network) ?: continue
            for (la in props.linkAddresses) {
                val addr = la.address as? Inet4Address ?: continue
                val ip = addr.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xff) }
                val mask = if (la.prefixLength == 0) 0 else -1 shl (32 - la.prefixLength)
                val bcast = ip or mask.inv()
                result += InetAddress.getByAddress(byteArrayOf((bcast ushr 24).toByte(), (bcast ushr 16).toByte(), (bcast ushr 8).toByte(), bcast.toByte()))
            }
        }
        return result
    }

    companion object {
        const val PORT_PS5 = 9302
        const val PROTOCOL_VERSION = "00030010"
        private const val SRCH = "SRCH * HTTP/1.1\ndevice-discovery-protocol-version:$PROTOCOL_VERSION\n"
    }
}
