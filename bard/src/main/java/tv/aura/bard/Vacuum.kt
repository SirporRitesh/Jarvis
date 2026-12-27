package tv.aura.bard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// The Xiaomi S10, over the home network only. Its key is used in this file and nowhere else: nothing here
// returns, logs or says it, and Gemini can only ask for the moves below. Design: docs/vacuum-security.md

enum class VacuumMove { PAUSE, DOCK }

private const val ASLEEP = 0
private const val IDLE = 1
private const val PAUSED = 2
private const val RETURNING = 3
private const val DOCKED = 4
private const val UPDATING = 8

/** Where the S10 keeps each thing, from Xiaomi's published list for ijai.vacuum.v17. */
internal enum class Spot(val siid: Int, val piid: Int) {
    STATUS(2, 1), FAULT(2, 2), MODE(2, 4), AREA(2, 8), BATTERY(3, 1), TANK(7, 3), CLOTH(7, 4), SUCTION(7, 5), WATER(7, 6), BUILDING_MAP(10, 14), NEW_MAP(10, 19)
}

/** The robot's messages. [send] gives a message to an address and returns the answers. */
internal class Miio(private val did: String, private val token: ByteArray, private val send: (ByteArray, List<String>) -> List<Pair<ByteArray, String>>) {
    var address = ""

    // The robot ignores a number it has seen lately, so each start of the app continues from a new one.
    private companion object { val number = AtomicInteger((System.currentTimeMillis() / 1000 % 1_000_000).toInt() * 1000) }

    private val device = did.toLong().toInt()

    private fun find(): Int {
        val near = if (address.isEmpty()) emptyList() else listOf(address, address.substringBeforeLast('.') + ".255")
        repeat(3) {
            for ((data, from) in send(HELLO, near + "255.255.255.255")) {
                if (data.size == 32 && data.int(8) == device) {
                    address = from
                    return data.int(12)
                }
            }
        }
        error("no answer")
    }

    private fun ask(method: String, params: String): JsonElement {
        repeat(3) {
            val stamp = find() + 1
            val id = number.incrementAndGet()
            for ((data, _) in send(pack(token, device, stamp, """{"id": $id, "method": "$method", "params": $params}"""), listOf(address))) {
                val reply = Json.parseToJsonElement(unpack(token, data)).jsonObject
                if (reply["id"]?.jsonPrimitive?.int == id) return reply["result"] ?: error("refused")
            }
        }
        error("no answer")
    }

    fun read(what: List<Spot>): Map<Spot, Int> = ask("get_properties", what.joinToString(", ", "[", "]") { """{"did": "$did", "siid": ${it.siid}, "piid": ${it.piid}}""" })
        .jsonArray.map { it.jsonObject }.mapNotNull { found ->
            val spot = what.find { it.siid == found["siid"]?.jsonPrimitive?.int && it.piid == found["piid"]?.jsonPrimitive?.int }
            val value = found["value"]?.jsonPrimitive?.intOrNull
            if (spot != null && value != null) spot to value else null
        }.toMap()

    fun status() = read(listOf(Spot.STATUS))[Spot.STATUS] ?: error("no status")

    /** Only what [startClean] needs can be written: there is no way here to touch maps, schedules or anything else. */
    fun set(values: Map<Spot, Int>) {
        require(values.keys.all { it in setOf(Spot.MODE, Spot.SUCTION, Spot.WATER) })
        ask("set_properties", values.entries.joinToString(", ", "[", "]") { (spot, value) -> """{"did": "$did", "siid": ${spot.siid}, "piid": ${spot.piid}, "value": $value}""" })
    }

    private fun act(service: Int, action: Int) {
        val code = ask("action", """{"did": "$did", "siid": $service, "aiid": $action, "in": []}""").jsonObject["code"]?.jsonPrimitive?.int
        check(code == 0) { "refused, code $code" }
    }

    fun start() = act(2, 1)
    fun pause() = act(2, 2)
    fun dock() = act(3, 1)
}

internal val HELLO = byteArrayOf(0x21, 0x31, 0, 0x20) + ByteArray(28) { -1 }

private fun ByteArray.int(at: Int) = (0..3).fold(0) { sum, i -> (sum shl 8) or (this[at + i].toInt() and 255) }
private fun Int.bytes() = ByteArray(4) { (this shr (24 - 8 * it)).toByte() }
private fun md5(data: ByteArray) = MessageDigest.getInstance("MD5").digest(data)
private fun aes(mode: Int, token: ByteArray, data: ByteArray): ByteArray {
    val key = md5(token)
    return Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(md5(key + token))) }.doFinal(data)
}

internal fun pack(token: ByteArray, device: Int, stamp: Int, message: String): ByteArray {
    val body = aes(Cipher.ENCRYPT_MODE, token, message.toByteArray())
    val head = byteArrayOf(0x21, 0x31) + (32 + body.size).bytes().drop(2) + ByteArray(4) + device.bytes() + stamp.bytes()
    return head + md5(head + token + body) + body
}

internal fun unpack(token: ByteArray, packet: ByteArray): String {
    require(packet.size > 32)
    val head = packet.copyOf(16)
    val body = packet.copyOfRange(32, packet.size)
    require(MessageDigest.isEqual(md5(head + token + body), packet.copyOfRange(16, 32))) { "not sealed with this key" }
    return String(aes(Cipher.DECRYPT_MODE, token, body)).trimEnd('\u0000')
}

/** Waits up to [tries] looks for one of [wanted], and returns the last status seen. */
private fun Miio.until(wanted: Set<Int>, tries: Int, pause: () -> Unit): Int {
    var now = status()
    repeat(tries) {
        if (now in wanted) return now
        pause()
        now = status()
    }
    return now
}

private val still = setOf(ASLEEP, IDLE, PAUSED)

internal fun move(robot: Miio, move: VacuumMove, wait: () -> Unit): String {
    val now = robot.status()
    if (now == DOCKED) return "The vacuum is already on its dock."
    if (now == UPDATING) return "The vacuum is updating itself, so I left it alone."
    if (move == VacuumMove.PAUSE) {
        if (now in still) return "The vacuum is not cleaning at the moment."
        robot.pause()
        return if (robot.until(still, 5, wait) in still) "The vacuum is paused." else "The vacuum has not stopped yet, Sir. Please try again."
    }
    robot.dock()
    return when (robot.until(setOf(RETURNING, DOCKED), 5, wait)) {
        RETURNING -> GOING
        DOCKED -> "The vacuum is on its dock."
        else -> "I asked the vacuum to go to its dock, but it has not set off."
    }
}

/** Why it must not start now, or null. */
private fun obstacle(now: Map<Spot, Int>, clean: Clean): String? = when {
    now[Spot.STATUS] in setOf(5, 6, 7) -> "The vacuum is already cleaning."
    now[Spot.STATUS] == UPDATING -> "The vacuum is updating itself, so I left it alone."
    // It reports being charged or on its way as "faults" too, all from 2100 to 2110.
    now.getValue(Spot.FAULT) != 0 && now.getValue(Spot.FAULT) !in 2100..2110 -> "The vacuum reports problem ${now[Spot.FAULT]}, so I have not started it. Please check it in the Xiaomi app."
    now.getValue(Spot.BATTERY) < 20 -> "The vacuum has only ${now[Spot.BATTERY]} percent battery, so I have not started it."
    now.getValue(Spot.BUILDING_MAP) != 0 || now.getValue(Spot.NEW_MAP) != 0 -> "The vacuum is busy with its map, so I have not started it."
    now.getValue(Spot.AREA) != 0 -> "The vacuum is set to clean only a part of the house, so I have not started it. Please check it in the Xiaomi app."
    clean.sucks && now.getValue(Spot.TANK) !in setOf(1, 3) -> "The dust box is not in the vacuum, so I have not started it."
    clean.mops && now.getValue(Spot.TANK) !in setOf(2, 3) -> "The water tank is not in the vacuum, so I have not started it."
    clean.mops && now.getValue(Spot.CLOTH) != 1 -> "The mop is not on the vacuum, so I have not started it."
    else -> null
}

internal fun startClean(robot: Miio, clean: Clean, wait: () -> Unit): String {
    val now = robot.read(Spot.entries)
    obstacle(now, clean)?.let { return it }
    val wanted = buildMap {
        put(Spot.MODE, clean.mode!!)
        if (clean.sucks) put(Spot.SUCTION, clean.suction!!)
        if (clean.mops) put(Spot.WATER, clean.water!!)
    }
    val change = wanted.filter { (spot, value) -> now[spot] != value }
    if (change.isNotEmpty()) {
        robot.set(change)
        if (robot.read(wanted.keys.toList()) != wanted) return "The vacuum did not accept those settings, so I have not started it."
    }
    robot.start()
    return if (robot.until(setOf(5, 6, 7), 20, wait) in 5..7) "The vacuum has started: ${describe(clean)}."
    else "I told the vacuum to start, but it has not set off yet. Please have a look."
}

internal const val GOING = "The vacuum is going to its dock."

/**
 * Follows it home, as it has been seen to stop halfway: then it is sent once more. Null if it arrived, or if
 * [wanted] turns false or it was put back to work meanwhile.
 */
internal fun follow(robot: Miio, wanted: () -> Boolean, wait: () -> Unit): String? {
    var again = true
    repeat(60) {
        wait()
        if (!wanted()) return null
        when (runCatching { robot.status() }.getOrNull()) {
            null, RETURNING -> Unit
            in still -> {
                if (!again) return LOST
                again = false
                runCatching { robot.dock() }
            }
            else -> return null
        }
    }
    return LOST
}

internal const val LOST = "Sir, the vacuum has not reached its dock. Please have a look."

// --- The key, and the network ----------------------------------------------------------------------

private const val ALIAS = "vacuum"
private fun store(context: Context) = context.getSharedPreferences("vacuum", Context.MODE_PRIVATE)
private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
private val padding = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

private fun open(sealed: String): List<String> {
    val private = keys().getKey(ALIAS, null) as PrivateKey
    val plain = Cipher.getInstance("RSA/ECB/OAEPPadding").apply { init(Cipher.DECRYPT_MODE, private, padding) }.doFinal(Base64.decode(sealed, Base64.DEFAULT))
    return String(plain).split(' ').also { require(it.size == 3 && it[0].all(Char::isDigit) && it[1].matches(Regex("[0-9a-f]{32}"))) }
}

private fun robot(context: Context): Miio? {
    val (did, token, first) = open(store(context).getString("sealed", null) ?: return null)
    return Miio(did, tv.aura.link.Link.unhex(token), ::exchange).apply { address = store(context).getString("address", null) ?: first }
}

private fun exchange(message: ByteArray, addresses: List<String>): List<Pair<ByteArray, String>> = DatagramSocket().use { socket ->
    socket.broadcast = true
    val places = addresses.map(InetAddress::getByName).filter { it.isSiteLocalAddress || it.hostAddress == "255.255.255.255" }
    for (place in places) runCatching { socket.send(DatagramPacket(message, message.size, place, 54321)) }
    val answers = mutableListOf<Pair<ByteArray, String>>()
    val end = System.currentTimeMillis() + 2000
    while (true) {
        socket.soTimeout = (end - System.currentTimeMillis()).toInt().takeIf { it > 0 } ?: break
        val packet = DatagramPacket(ByteArray(4096), 4096)
        try { socket.receive(packet) } catch (_: SocketTimeoutException) { break }
        answers += packet.data.copyOf(packet.length) to packet.address.hostAddress.orEmpty()
        // The robot's own hello says who it is; one answer to a direct message is all there is.
        if (addresses.size == 1 || packet.length == 32) break
    }
    answers
}

private val latest = AtomicInteger()

/** Blocks: call off the main thread. */
fun moveVacuum(context: Context, move: VacuumMove) = command(context) { move(it, move) { Thread.sleep(1000) } }

/** Blocks, as above. */
fun startVacuum(context: Context, clean: Clean) = command(context) { startClean(it, clean) { Thread.sleep(1000) } }

private fun command(context: Context, act: (Miio) -> String): String {
    val mine = latest.incrementAndGet()
    val robot = robot(context) ?: return "The vacuum is not connected to me yet."
    val said = try {
        act(robot)
    } catch (e: Exception) {
        Log.w("jarvis", "vacuum: ${e.message}")
        return "I could not reach the vacuum, so I don’t know whether it heard me."
    }
    store(context).edit().putString("address", robot.address).apply()
    if (said == GOING) thread { follow(robot, { latest.get() == mine }) { Thread.sleep(5000) }?.let { announce(context, it) } }
    return said
}

/**
 * How the PC hands the key over, once: it asks for this TV's public key and sends the vacuum's key encrypted to
 * it. The private half cannot leave this TV. The manifest lets only adb and Android itself call this.
 */
class VacuumKeyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hold = goAsync()
        thread {
            hold.resultData = runCatching {
                when (intent.action) {
                    "public" -> {
                        if (!keys().containsAlias(ALIAS)) KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                            initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_DECRYPT).setKeySize(2048)
                                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).build())
                        }.generateKeyPair()
                        Base64.encodeToString(keys().getCertificate(ALIAS).publicKey.encoded, Base64.NO_WRAP)
                    }
                    "keep" -> {
                        val sealed = intent.getStringExtra("sealed").orEmpty()
                        open(sealed)
                        store(context).edit().clear().putString("sealed", sealed).commit()
                        "kept"
                    }
                    "check" -> robot(context)?.let { "status " + it.status() } ?: "no key"
                    "forget" -> { store(context).edit().clear().commit(); keys().deleteEntry(ALIAS); "forgotten" }
                    else -> "?"
                }
            }.getOrElse { "failed: " + it.javaClass.simpleName }
            hold.finish()
        }
    }
}
