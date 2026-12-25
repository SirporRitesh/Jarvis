package tv.aura.bardmic

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File

/** THROWAWAY: times a speech engine without playing anything. Extras: engine, voice (optional). */
class TtsTimeActivity : Activity() {
    private lateinit var tts: TextToSpeech
    // A new sentence every time: engines cache repeats, which would flatter them.
    private val lines = listOf(
        "No, Sir, Finn Allen does not have a match today. His next one is tomorrow afternoon.",
        "It looks like a mild and dry evening in Ravet, Sir, so no umbrella should be needed.",
        "Let me check the fixtures for that, and I will have an answer for you shortly, Sir.",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = intent.getStringExtra("engine") ?: "com.google.android.tts"
        val wanted = intent.getStringExtra("voice")
        val born = SystemClock.elapsedRealtime()
        tts = TextToSpeech(this, { status ->
            log("$engine init status $status after ${SystemClock.elapsedRealtime() - born} ms")
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech finish()
            tts.language = java.util.Locale.UK
            if (wanted != null) tts.voices?.firstOrNull { it.name == wanted }?.let { tts.voice = it }
            run(1)
        }, engine)
    }

    private fun run(round: Int) {
        val out = File(cacheDir, "t$round.wav")
        val start = SystemClock.elapsedRealtime()
        fun since() = SystemClock.elapsedRealtime() - start
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private var first = -1L
            private var rate = 0
            override fun onStart(id: String) {}
            override fun onBeginSynthesis(id: String, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) { rate = sampleRateInHz }
            override fun onAudioAvailable(id: String, audio: ByteArray) { if (first < 0) first = since() }
            override fun onDone(id: String) {
                val seconds = if (rate > 0) (out.length() - 44) / 2.0 / rate else 0.0
                log("round $round voice ${tts.voice?.name}: first audio $first ms, done ${since()} ms, speech ${"%.1f".format(seconds)} s")
                if (round < 3) run(round + 1) else runOnUiThread { finish() }
            }
            @Deprecated("needed") override fun onError(id: String) { log("round $round failed"); runOnUiThread { finish() } }
        })
        tts.synthesizeToFile(lines[round - 1] + " " + System.currentTimeMillis() % 100, null, out, "r$round")
    }

    private fun log(s: String) { Log.i("ttstime", s) }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }
}
