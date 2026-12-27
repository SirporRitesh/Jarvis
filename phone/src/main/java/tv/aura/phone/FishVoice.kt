package tv.aura.phone

import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val FISH_URL = "https://api.fish.audio/v1/tts"
private const val LIMIT_MS = 5000

/** One request to Fish Audio. [cancel] may be called from any thread. */
class FishRequest(private val text: String) {
    private var connection: HttpURLConnection? = null
    private var cancelled = false

    fun cancel() {
        val open = synchronized(this) { cancelled = true; connection }
        // Closing a socket counts as network work, which the main thread may not do.
        if (open != null) thread { open.disconnect() }
    }

    /** The MP3 bytes. Throws on a non-200 status, after five seconds in all, or when cancelled. */
    fun mp3(): ByteArray {
        val start = SystemClock.elapsedRealtime()
        val http = URL(FISH_URL).openConnection() as HttpURLConnection
        synchronized(this) {
            if (cancelled) throw IOException("cancelled")
            connection = http
        }
        // The socket timeouts restart with every read, so a slow trickle needs its own limit.
        val watchdog = java.util.Timer()
        watchdog.schedule(object : java.util.TimerTask() { override fun run() = http.disconnect() }, LIMIT_MS.toLong())
        try {
            http.connectTimeout = LIMIT_MS
            http.readTimeout = LIMIT_MS
            http.requestMethod = "POST"
            http.doOutput = true
            http.setRequestProperty("Authorization", "Bearer ${BuildConfig.FISH_API_KEY}")
            http.setRequestProperty("Content-Type", "application/json")
            http.setRequestProperty("model", "s2.1-pro-free")
            val body = buildJsonObject {
                put("text", text)
                // Left out until a real voice is filled in; Fish then uses its default voice.
                BuildConfig.FISH_REFERENCE_ID.takeIf { it.isNotEmpty() && it != "YOUR_REFERENCE_ID" }
                    ?.let { put("reference_id", it) }
                put("format", "mp3")
                put("latency", "balanced")
            }
            http.outputStream.use { it.write(body.toString().toByteArray()) }
            if (http.responseCode != 200) throw IOException("status ${http.responseCode}")
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            http.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    bytes.write(buffer, 0, read)
                    if (SystemClock.elapsedRealtime() - start > LIMIT_MS) throw IOException("timed out")
                }
            }
            if (synchronized(this) { cancelled } || SystemClock.elapsedRealtime() - start > LIMIT_MS) {
                throw IOException("timed out or cancelled")
            }
            return bytes.toByteArray()
        } finally {
            watchdog.cancel()
            http.disconnect()
        }
    }
}
