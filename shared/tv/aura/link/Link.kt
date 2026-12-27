package tv.aura.link

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What Jarvis on the TV and the phone app say to each other over the home network, encrypted with a key
 * only the two of them hold. A message says which way it goes and when it was sent, so it cannot be turned
 * around or replayed later.
 */
object Link {
    const val PORT = 47811
    const val REQUEST = "request"
    const val REPLY = "reply"
    const val ASK = "ask" // phone to TV, inside a link
    const val TELL = "tell" // phone to TV: an alarm was cancelled there
    const val SERVICE = "_aurajarvis._tcp" // how the TV finds the phone again
    const val KEPT = "kept" // the phone has saved an alarm
    const val STOPPED = "Stopped."
    private const val MAX_AGE_MS = 120_000L

    fun newKey() = ByteArray(32).also { SecureRandom().nextBytes(it) }

    fun seal(key: ByteArray, way: String, text: String, now: Long = System.currentTimeMillis()): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        return iv + cipher(Cipher.ENCRYPT_MODE, key, iv, way).doFinal("$now\n$text".toByteArray())
    }

    /** Null if the key is wrong, the message was altered, it goes the other way, or it is old. */
    fun open(key: ByteArray, way: String, sealed: ByteArray, now: Long = System.currentTimeMillis()): String? =
        runCatching {
            val plain = String(cipher(Cipher.DECRYPT_MODE, key, sealed.copyOf(12), way)
                .doFinal(sealed, 12, sealed.size - 12))
            val sent = plain.substringBefore('\n').toLong()
            plain.substringAfter('\n').takeIf { kotlin.math.abs(now - sent) <= MAX_AGE_MS }
        }.getOrNull()

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray, way: String) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(way.toByteArray())
        }

    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    fun unhex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

private val codeWords = Regex("(?i)\\b(otp|one.?time|verification|code|passcode|password|pin)\\b")
private val codeDigits = Regex("\\b\\d{4,8}\\b")

/** The TV is shared, so a line carrying a sign-in code is not sent to it. */
fun hideCodes(line: String) =
    if (codeWords.containsMatchIn(line) && codeDigits.containsMatchIn(line)) "(a code, hidden)" else line
