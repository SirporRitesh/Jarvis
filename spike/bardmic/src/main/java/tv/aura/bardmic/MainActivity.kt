package tv.aura.bardmic

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.abs

/** THROWAWAY: can this TV's remote mic be heard, and does the key allow audio plus Google Search? */
class MainActivity : Activity() {
    private lateinit var out: TextView
    private var recognizer: SpeechRecognizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 32) }
        fun button(label: String, action: () -> Unit) =
            root.addView(Button(this).apply { text = label; setOnClickListener { action() } })
        button("Record 6 seconds, send to Gemini") { record() }
        for (lang in listOf("en-IN", "hi-IN", "te-IN")) button("Android speech: $lang") { recognise(lang) }
        out = TextView(this).apply { textSize = 18f }
        root.addView(ScrollView(this).apply { addView(out) })
        setContentView(root)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        log("key present: ${BuildConfig.GEMINI_API_KEY.isNotEmpty()}; recognizer: ${SpeechRecognizer.isRecognitionAvailable(this)}")
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) log("key ${KeyEvent.keyCodeToString(event.keyCode)}")
        return super.dispatchKeyEvent(event)
    }

    private fun log(line: String) = runOnUiThread {
        Log.i("bardmic", line)
        out.text = "$line\n${out.text}"
    }

    @SuppressLint("MissingPermission")
    private fun record() = thread {
        try {
            val rate = 16000
            val pcm = ByteArray(rate * 2 * 6)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, rate * 2)
            log("speak now… (device ${mic.preferredDevice?.productName ?: "default"})")
            mic.startRecording()
            var n = 0
            while (n < pcm.size) {
                val read = mic.read(pcm, n, pcm.size - n)
                if (read <= 0) break
                n += read
            }
            log("input: ${mic.routedDevice?.productName} type ${mic.routedDevice?.type}")
            mic.stop(); mic.release()
            val samples = ByteBuffer.wrap(pcm, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            var peak = 0
            while (samples.hasRemaining()) peak = maxOf(peak, abs(samples.get().toInt()))
            log("recorded $n bytes, peak $peak (near 0 means silence)")
            ask(wav(pcm.copyOf(n), rate))
        } catch (e: Exception) {
            log("record failed: $e")
        }
    }

    private fun wav(pcm: ByteArray, rate: Int): ByteArray =
        ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()

    private fun ask(audio: ByteArray) {
        if (BuildConfig.GEMINI_API_KEY.isEmpty()) return log("no key in local.properties; not sending")
        val parts = JSONArray()
            .put(JSONObject().put("text", "First write what you heard, then answer it in the same language."))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/wav")
                .put("data", Base64.encodeToString(audio, Base64.NO_WRAP))))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", BuildConfig.GEMINI_API_KEY)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
        log("Gemini HTTP $code: ${text.take(1500)}")
    }

    private fun recognise(lang: String) {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { log("$lang: speak now…") }
                override fun onResults(results: Bundle) {
                    log("$lang heard: ${results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()}")
                }
                override fun onError(error: Int) { log("$lang error $error") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang))
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        super.onDestroy()
    }
}
