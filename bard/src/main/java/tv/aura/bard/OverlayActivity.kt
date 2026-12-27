package tv.aura.bard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A small card over whatever is on screen. It listens as soon as it opens; Back closes it. */
class OverlayActivity : ComponentActivity() {
    private val chat: ChatViewModel by viewModels()
    private var askingMic = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        askingMic = false
        if (granted) chat.listen() else chat.notice = "Jarvis needs the microphone permission to hear you."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connect(chat, this)
        setContent { Card(chat, ::mic, ::finish) }
        if (savedInstanceState == null && !askFromPhone()) mic()
    }

    // The button pressed again: stop listening, or listen once more.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (askFromPhone()) return
        if (chat.listening) chat.finishListening() else mic()
    }

    private fun askFromPhone(): Boolean {
        FromPhone.news?.let {
            FromPhone.news = null
            chat.announce(it)
            return true
        }
        val words = FromPhone.question ?: return false
        FromPhone.question = null
        if (chat.listening) chat.cancelListening()
        chat.ask(words)
        return true
    }

    // Once covered or left, it is gone; it never waits in the background with the microphone.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !askingMic) finish()
    }

    private fun mic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) chat.listen()
        else if (!askingMic) {
            askingMic = true
            askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

/** Opens the microphone once Jarvis has finished asking something. */
@Composable
fun ListenForAnswer(chat: ChatViewModel, mic: () -> Unit) {
    val asked = chat.turns.size.takeIf { chat.turns.lastOrNull()?.asks == true }
    val heard = remember(asked) { booleanArrayOf(false) }
    LaunchedEffect(asked, chat.speaking) {
        if (asked == null) return@LaunchedEffect
        if (chat.speaking) { heard[0] = true; return@LaunchedEffect }
        delay(if (heard[0]) 300 else 10_000) // the voice takes a moment to start, and may fail
        if (!chat.listening && !chat.busy) mic()
    }
}

@Composable
private fun Card(chat: ChatViewModel, mic: () -> Unit, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val turn = chat.turns.lastOrNull()
    LaunchedEffect(Unit) { focus.requestFocus() }
    ListenForAnswer(chat, mic)
    LaunchedEffect(chat.turns.size) { scroll.scrollTo(0) }
    // After a TV action there is nothing to read, so get out of the way.
    LaunchedEffect(chat.turns.size, chat.listening, turn?.command) {
        if (turn?.command == true && !turn.stay && !chat.listening) {
            delay(1500)
            close()
        } else if (turn?.announced == true && !chat.listening) {
            delay(15_000)
            close()
        }
    }
    Box(Modifier.fillMaxSize().padding(bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.width(640.dp)
                .background(Night.copy(alpha = 0.92f), RoundedCornerShape(24.dp))
                .border(2.dp, Ring, RoundedCornerShape(24.dp))
                .onPreviewKeyEvent {
                    val step = when (it.key) {
                        Key.DirectionUp -> -120f
                        Key.DirectionDown -> 120f
                        else -> return@onPreviewKeyEvent false
                    }
                    if (it.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(step) }
                    true
                }
                .focusRequester(focus)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (chat.listening) chat.finishListening() else mic()
                }
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (chat.listening) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MicIcon(Ink)
                    Words(chat.hearing, 20)
                }
            } else {
                turn?.let { Words(it.question, 15, Dim) }
                Column(Modifier.heightIn(max = 190.dp).verticalScroll(scroll)) {
                    turn?.answer?.blocks?.forEach { Words("${it.marker} ${it.text}".trim(), 18) }
                    turn?.error?.let { Words(it, 18) }
                    if (turn != null && turn.answer == null && turn.error == null) {
                        Words(turn.status.ifEmpty { "Thinking…" }, 18, Dim)
                    }
                }
                chat.notice?.let { Words(it, 16) }
                if (turn?.command != true || turn.stay) Words("OK to speak · Back to close", 13, Dim)
            }
        }
    }
}
