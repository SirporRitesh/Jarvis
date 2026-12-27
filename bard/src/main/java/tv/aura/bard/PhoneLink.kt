package tv.aura.bard

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import tv.aura.link.Link

private fun store(context: Context) = context.getSharedPreferences("phone", Context.MODE_PRIVATE)

fun rememberPhone(context: Context, host: String, key: String) =
    store(context).edit().putString("host", host).putString("key", key).apply()

fun phoneKey(context: Context): ByteArray? = store(context).getString("key", null)?.let(Link::unhex)

private fun connected(host: String): Socket? {
    val socket = Socket()
    return runCatching { socket.apply { connect(InetSocketAddress(host, Link.PORT), 2500) } }
        .onFailure { socket.close() }.getOrNull()
}

/** The phone's address if the router has given it a new one. Only the shared key proves it is that phone. */
private fun findPhone(context: Context): String? {
    val network = context.getSystemService(NsdManager::class.java)
    val address = CompletableFuture<String>()
    val search = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(service: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            network.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = Unit
                override fun onServiceResolved(info: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    (info.host as? Inet4Address)?.hostAddress?.let(address::complete)
                }
            })
        }
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onServiceLost(service: NsdServiceInfo) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) { address.cancel(false) }
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
    }
    network.discoverServices(Link.SERVICE, NsdManager.PROTOCOL_DNS_SD, search)
    return runCatching { address.get(4, TimeUnit.SECONDS) }.getOrNull()
        .also { runCatching { network.stopServiceDiscovery(search) } }
}

/** Asks the phone app to do something and returns what it says, or why it could not. Blocks: call off the main thread. */
fun callPhone(context: Context, request: String): String =
    if (phoneKey(context) == null) "Your phone is not connected yet. Open Jarvis on it and tap Connect."
    else askPhone(context, request) ?: "I can’t reach your phone. Check it is on this Wi-Fi, or connect it again from the phone."

/** The phone's answer, or null if it is not connected or did not answer. */
fun askPhone(context: Context, request: String): String? {
    val key = phoneKey(context) ?: return null
    var host = store(context).getString("host", null).orEmpty()
    return try {
        // Looked for only when nothing was sent yet, so no request is ever made twice.
        val socket = connected(host) ?: findPhone(context)?.let { host = it; connected(it) } ?: error("not found")
        socket.use {
            it.soTimeout = 5000
            val sealed = Link.seal(key, Link.REQUEST, request)
            DataOutputStream(it.getOutputStream()).apply { writeInt(sealed.size); write(sealed); flush() }
            val input = DataInputStream(it.getInputStream())
            val size = input.readInt()
            require(size in 13..65_536)
            val reply = ByteArray(size).also(input::readFully)
            Link.open(key, Link.REPLY, reply)?.also { rememberPhone(context, host, Link.hex(key)) }
        }
    } catch (e: Exception) {
        Log.w("jarvis", "phone: ${e.message}")
        null
    }
}
