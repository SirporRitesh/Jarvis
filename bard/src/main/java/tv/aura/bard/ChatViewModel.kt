package tv.aura.bard

import android.graphics.Bitmap
import android.media.AudioManager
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
    val command: Boolean = false, // an action, not a chat answer
    val stay: Boolean = false, // the action has something to read
    val asks: Boolean = false, // Jarvis wants an answer, so the microphone opens after it
    val announced: Boolean = false, // a timer or reminder; nobody asked just now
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
    var device: ((Command, String, (Done) -> Unit) -> Unit)? = null // command, last answer, reply
    var audio: AudioManager? = null
    // A TV action's short confirmation finishes even if the action takes Jarvis off the screen.
    private var keepTalking = false
    private var cleaning: Clean? = null // being settled, one question at a time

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
        // TV actions are left out, or the model learns to say "Opening Netflix" without doing it.
        val history = turns.filterNot { it.command }.map { it.question to it.raw }
        turns += Turn(question.trim())
        val index = turns.lastIndex
        val mine = chat
        speaker?.stop()
        hushed = false
        keepTalking = false
        val step = cleaning?.let { hear(it, question) }
        cleaning = null
        if (step != null && step != CleanStep.Leave) {
            next(index, step)
            return
        }
        val command = parseCommand(question)
        if (command != null && device != null) {
            perform(index, command)
            return
        }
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
                val action = result.action
                if (action != null) {
                    main.post { if (mine == chat) perform(index, action) }
                    return@thread
                }
                val raw = if (result.reply.startsWith("DO:")) "I can’t do that on the TV yet." else honest(result.reply)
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

    /** A timer or reminder that is due. */
    fun announce(words: String) {
        cancelListening()
        cleaning = null
        notice = null
        turns += Turn("Jarvis", parseAnswer(words), words, command = true, stay = true, announced = true)
        hushed = false
        keepTalking = true
        speaker?.say(words)
    }

    private fun next(index: Int, step: CleanStep) {
        val (say, asks) = when (step) {
            is CleanStep.Start -> return perform(index, Command.RunClean(step.clean))
            is CleanStep.Ask -> { cleaning = step.clean; step.say to true }
            is CleanStep.Drop -> step.say to false
            CleanStep.Leave -> return
        }
        turns[index] = turns[index].copy(answer = parseAnswer(say), raw = say, command = true, stay = asks, asks = asks)
        keepTalking = true
        if (!hushed) speaker?.say(say)
    }

    private fun perform(index: Int, command: Command) {
        if (command is Command.Clean) return next(index, when {
            command.room -> CleanStep.Drop("I can only clean the whole house for now, Sir, so I have not started it.")
            command.whole -> CleanStep.Start(command.clean)
            else -> question(command.clean)
        })
        val last = turns.take(index).lastOrNull { !it.command }?.raw.orEmpty()
        val mine = chat
        device?.invoke(command, spokenText(last)) { done ->
            if (mine == chat) {
                turns[index] = turns[index].copy(
                    answer = parseAnswer(done.show), raw = done.show, command = true, stay = done.stay)
                keepTalking = true
                if (!hushed) speaker?.say(done.say)
            }
        }
    }

    fun retry() {
        turns.lastOrNull()?.takeIf { it.error != null }?.let { ask(it.question) }
    }

    fun listen() {
        if (listening || busy) return
        notice = null
        keepTalking = false
        speaker?.stop() // or the mic would hear Jarvis
        hearing = "Listening…"
        listening = true
        val mine = Recorder(audio).also { recorder = it }
        thread {
            var heard = ""
            var problem: String? = null
            try {
                val wav = mine.record()
                if (wav != null) {
                    main.post { if (recorder === mine) hearing = "One moment…" }
                    heard = withoutName(Api.transcribe(wav))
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
        cleaning = null
        if (!keepTalking) speaker?.stop()
        cancelListening()
        turns.clear()
        notice = null
    }

    override fun onCleared() {
        cancelListening()
        if (!keepTalking) speaker?.stop() // the speaker is shared, so it is not closed
    }
}
