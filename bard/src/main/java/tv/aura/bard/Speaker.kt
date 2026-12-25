package tv.aura.bard

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

private const val GOOGLE = "com.google.android.tts"

// Google's British male voices, for when Fish Audio cannot be reached. The online one sounds more natural.
private val preferred = listOf("en-gb-x-rjs-network", "en-gb-x-rjs", "en-gb-x-gbd", "en-gb-x-gbb")

/** One piece waiting to be heard: Fish Audio's MP3, or words for Google when Fish failed. */
private class Line(val text: String, val mp3: File?)

/** Everything belonging to what is being said now, so that Stop can throw all of it away at once. */
private class Batch {
    val fetcher = Executors.newSingleThreadExecutor()
    val playlist = ArrayDeque<Line>()
    var fetching = 0
    @Volatile var request: FishRequest? = null
    @Volatile var cancelled = false
    @Volatile var fishFailed = false // the rest of this reply goes to Google, without waiting again

    fun cancel() {
        cancelled = true
        fetcher.shutdownNow()
        request?.cancel()
        playlist.forEach { it.mp3?.delete() }
        playlist.clear()
    }
}

/**
 * Reads lines aloud in order with Fish Audio, or with Google's voices if that fails. The TV's own speech
 * setting is left alone. Call from the main thread only.
 */
class Speaker(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** True from the first sound until the last queued piece ends. */
    var speaking by mutableStateOf(false)
        private set

    private var batch = Batch()
    private var current: Line? = null
    private var player: MediaPlayer? = null
    private var utterance = "" // the Google utterance that ends the current line
    private var count = 0

    private var ready = false
    private var failed = false
    private var waiting: (() -> Unit)? = null
    private val google: TextToSpeech = TextToSpeech(app, { status ->
        main.post {
            ready = status == TextToSpeech.SUCCESS
            failed = !ready
            Log.i("jarvis", "Google speech ready: $ready")
            if (ready) listen()
            waiting?.invoke()
            waiting = null
        }
    }, GOOGLE)

    private fun listen() {
        google.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) { main.post { if (current != null) speaking = true } }
            override fun onDone(id: String) = over(id)
            override fun onStop(id: String, interrupted: Boolean) = over(id)
            @Deprecated("Needed by the base class")
            override fun onError(id: String) = over(id)
            override fun onError(id: String, errorCode: Int) = over(id)
            private fun over(id: String) { main.post { if (id == utterance) next() } }
        })
    }

    fun say(text: String) {
        val mine = batch
        for (piece in speechChunks(text)) {
            if (BuildConfig.FISH_API_KEY.isEmpty()) {
                mine.playlist += Line(piece, null)
                continue
            }
            mine.fetching++
            mine.fetcher.execute {
                val line = Line(piece, fetch(mine, piece))
                main.post {
                    if (mine.cancelled) { line.mp3?.delete(); return@post }
                    mine.fetching--
                    mine.playlist += line
                    play()
                }
            }
        }
        play()
    }

    // Runs on the batch's own thread, one piece after another, so the order is kept.
    private fun fetch(mine: Batch, text: String): File? {
        if (mine.fishFailed || mine.cancelled) return null
        val request = FishRequest(text).also { mine.request = it }
        if (mine.cancelled) return null
        return try {
            val asked = android.os.SystemClock.elapsedRealtime()
            val bytes = request.mp3()
            Log.i("jarvis", "Fish Audio: ${android.os.SystemClock.elapsedRealtime() - asked} ms for ${text.length} characters")
            File.createTempFile("say", ".mp3", app.cacheDir).apply { writeBytes(bytes) }
        } catch (e: Exception) {
            if (!mine.cancelled) Log.w("jarvis", "Fish Audio failed: ${e.message}")
            mine.fishFailed = true
            null
        }
    }

    fun stop() {
        batch.cancel()
        batch = Batch()
        release()
        current = null
        utterance = ""
        waiting = null
        google.stop()
        speaking = false
    }

    fun close() {
        stop()
        google.shutdown()
    }

    private fun play() {
        if (current != null) return
        val line = batch.playlist.removeFirstOrNull()
        if (line == null) {
            if (batch.fetching == 0) speaking = false
            return
        }
        current = line
        if (line.mp3 != null) playMp3(line) else playGoogle(line)
    }

    private fun next() {
        release()
        current = null
        utterance = ""
        play()
    }

    private fun release() {
        player?.release()
        player = null
        current?.mp3?.delete()
    }

    private fun playMp3(line: Line) {
        val media = MediaPlayer().also { player = it }
        // If the file cannot be played, Google reads the same words.
        fun useGoogle() {
            release()
            current = Line(line.text, null).also(::playGoogle)
        }
        try {
            media.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            media.setDataSource(line.mp3!!.path)
            media.setOnPreparedListener { it.start(); speaking = true; Log.i("jarvis", "playing Fish Audio") }
            media.setOnCompletionListener { next() }
            media.setOnErrorListener { _, _, _ -> useGoogle(); true }
            media.prepareAsync()
        } catch (e: Exception) {
            useGoogle()
        }
    }

    private fun playGoogle(line: Line) {
        if (failed) { main.post { if (current === line) next() }; return }
        if (!ready) { waiting = { if (current === line) playGoogle(line) }; return }
        val tag = spokenLanguage(line.text)
        google.language = Locale.forLanguageTag(tag)
        if (tag == "en-GB") {
            val voices = runCatching { google.voices }.getOrNull().orEmpty()
            preferred.firstNotNullOfOrNull { wanted -> voices.firstOrNull { it.name.startsWith(wanted) } }
                ?.let { google.voice = it }
        }
        utterance = "line${count++}"
        val result = google.speak(line.text.take(3900), TextToSpeech.QUEUE_FLUSH, null, utterance)
        Log.i("jarvis", "speak $tag with Google result $result")
        if (result != TextToSpeech.SUCCESS) main.post { if (current === line) next() }
    }
}
