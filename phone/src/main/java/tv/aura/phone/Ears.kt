package tv.aura.phone

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/** Turns speech into words on the phone itself. Nothing is sent anywhere: if that is not possible it says so instead. */
class Ears(private val context: Context, private val names: List<String>) {
    private var recognizer: SpeechRecognizer? = null
    private val store = context.getSharedPreferences("ears", Context.MODE_PRIVATE)

    /** Someone has begun to speak and what they said is not known yet. */
    var hearing = false
        private set

    private fun request(language: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // The names to expect, so a name is not heard as an ordinary word.
        .putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(names + names.map { "call $it" }))

    /** [done] gets the guesses, likeliest first, or none if nothing was understood. [fail] gets words for the owner. */
    fun listen(partly: (String) -> Unit, level: (Float) -> Unit, fail: (String) -> Unit, retry: Boolean = true, done: (List<String>) -> Unit) {
        stop()
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return fail("This phone cannot understand speech offline. You can type instead.")
        val mine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = mine
        fun words(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
        mine.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(results: Bundle?) { if (recognizer === mine) words(results).firstOrNull()?.let(partly) }
            override fun onResults(results: Bundle?) { if (recognizer === mine) { stop(); done(words(results)) } }
            override fun onRmsChanged(db: Float) { if (recognizer === mine) level(((db + 2) / 12).coerceIn(0f, 1f)) }
            override fun onBeginningOfSpeech() { if (recognizer === mine) hearing = true }
            override fun onError(error: Int) {
                if (recognizer !== mine) return
                Log.w("jarvis", "speech: error $error")
                stop()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> done(emptyList())
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        if (retry) findLanguage { found ->
                            if (found) listen(partly, level, fail, retry = false, done) else fail(DOWNLOADING)
                        } else fail(DOWNLOADING)
                    else -> fail("I could not listen just now, Sir. Please try again.")
                }
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(type: Int, params: Bundle?) = Unit
        })
        mine.startListening(request(store.getString("language", null) ?: BEST))
    }

    /** Indian English if the phone has it, or else any English it has. Asks the phone to fetch Indian English meanwhile. */
    private fun findLanguage(then: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 33) return then(false)
        val mine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = mine
        mine.checkRecognitionSupport(request(BEST), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                if (recognizer !== mine) return
                val have = support.installedOnDeviceLanguages
                Log.i("jarvis", "speech languages here: $have, on the way: ${support.pendingOnDeviceLanguages}")
                val use = have.firstOrNull { it == BEST } ?: have.firstOrNull { it.startsWith("en") }
                if (BEST !in have) mine.triggerModelDownload(request(BEST))
                if (use != null) store.edit().putString("language", use).apply()
                then(use != null)
            }
            override fun onError(error: Int) { if (recognizer === mine) then(false) }
        })
    }

    /** Checks now and then whether the better language has arrived. */
    fun prepare() { if (store.getString("language", null) != BEST) findLanguage { stop() } }

    fun stop() {
        hearing = false
        recognizer?.run { cancel(); destroy() }
        recognizer = null
    }

    private companion object {
        const val BEST = "en-IN"
        const val DOWNLOADING = "Your phone is still fetching English for offline use. Please try again in a few minutes, or type instead."
    }
}
