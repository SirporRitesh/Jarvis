package tv.aura.bard

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlin.concurrent.thread

data class Turn(
    val question: String,
    val answer: Answer? = null,
    val raw: String = "",
    val error: String? = null,
    val status: String = "", // what Bard says while it searches
    val images: List<Bitmap> = emptyList(),
)

/** Holds the open chat only. Nothing is saved. */
class ChatViewModel : ViewModel() {
    val turns = mutableStateListOf<Turn>()
    var listening by mutableStateOf(false)
        private set
    var hearing by mutableStateOf("")
        private set
    var notice by mutableStateOf<String?>(null)
    var speaker: Speaker? = null

    private val main = Handler(Looper.getMainLooper())
    private var recorder: Recorder? = null
    private var hushed = false // Stop was pressed: the rest of this reply is not read out
    private var chat = 0 // bumped on reset so late replies are dropped

    val busy get() = turns.lastOrNull()?.let { it.answer == null && it.error == null } == true

    val speaking get() = speaker?.speaking == true

    fun hush() {
        hushed = true
        speaker?.stop()
    }

    fun ask(question: String) {
        if (question.isBlank() || busy) return
        if (turns.lastOrNull()?.error != null) turns.removeAt(turns.lastIndex)
        notice = null
        val history = turns.map { it.question to it.raw }
        turns += Turn(question.trim())
        val index = turns.lastIndex
        val mine = chat
        speaker?.stop()
        hushed = false
        fun update(change: (Turn) -> Turn) = main.post { if (mine == chat) turns[index] = change(turns[index]) }
        fun speak(line: String) = main.post { if (mine == chat && !hushed) speaker?.say(line) }
        thread {
            try {
                val result = converse(
                    ask = { notes, maySearch -> Api.answer(history, question, notes, maySearch) },
                    search = Api::search,
                    say = { line ->
                        update { it.copy(status = line) }
                        speak(line)
                    })
                val raw = result.reply
                val answer = parseAnswer(raw)
                update { it.copy(answer = answer, raw = raw) }
                speak(spokenText(raw))
                if (answer.wantsImages) {
                    val pictures = result.images.asSequence().mapNotNull(Api::image).take(3).toList()
                    update { it.copy(images = pictures) }
                }
            } catch (e: Exception) {
                val message = (e as? Trouble)?.message ?: "Something went wrong. Try again."
                update { it.copy(error = message) }
                speak(message)
            }
        }
    }

    fun retry() {
        turns.lastOrNull()?.takeIf { it.error != null }?.let { ask(it.question) }
    }

    fun listen() {
        if (listening || busy) return
        notice = null
        speaker?.stop() // or the mic would hear Jarvis
        hearing = "Listening…"
        listening = true
        val mine = Recorder().also { recorder = it }
        thread {
            var heard = ""
            var problem: String? = null
            try {
                val wav = mine.record()
                if (wav != null) {
                    main.post { if (recorder === mine) hearing = "One moment…" }
                    heard = Api.transcribe(wav)
                }
                if (heard.isEmpty()) problem = "I didn’t catch that. Try again."
            } catch (e: Exception) {
                problem = (e as? Trouble)?.message ?: "The microphone did not work."
            }
            main.post {
                if (recorder !== mine || mine.cancelled) return@post
                listening = false
                notice = problem
                ask(heard)
            }
        }
    }

    fun finishListening() { recorder?.stop = true }

    fun cancelListening() {
        recorder?.cancelled = true
        listening = false
    }

    fun reset() {
        chat++
        speaker?.stop()
        cancelListening()
        turns.clear()
        notice = null
    }

    override fun onCleared() {
        cancelListening()
        speaker?.close()
    }
}
