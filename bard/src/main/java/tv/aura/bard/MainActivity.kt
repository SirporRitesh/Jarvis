package tv.aura.bard

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.core.animateDpAsState
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.view.KeyEvent as AndroidKeyEvent
import android.view.SoundEffectConstants
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

internal val Night = Color(0xFF131314)
internal val Surface = Color(0xFF1E1F20)
internal val Ink = Color(0xFFE3E3E3)
internal val Dim = Color(0xFF9A9B9C)
internal val Ring = Color(0xFFA8C7FA)
private val Gold = Color(0xFFFFC36B) // the ring beside the orb
private val Tint = listOf(Color(0xFF4796E3), Color(0xFF9177C7), Color(0xFFCA6673))

class MainActivity : ComponentActivity() {
    private val chat: ChatViewModel by viewModels()

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) chat.listen() else chat.notice = "Jarvis needs the microphone permission to hear you."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connect(chat, this)
        setContent { Screen(chat, ::mic, newChat = chat::reset) }
    }

    // Leaving the app ends the chat.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) chat.reset()
    }

    private var swallowPlayPause = false

    // Play/Pause silences Jarvis. Its key-up is kept too, so it does not start music behind the app.
    override fun dispatchKeyEvent(event: AndroidKeyEvent): Boolean {
        if (event.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || event.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (event.action == AndroidKeyEvent.ACTION_DOWN && chat.speaking) {
                chat.hush()
                swallowPlayPause = true
            }
            if (swallowPlayPause) {
                if (event.action == AndroidKeyEvent.ACTION_UP) swallowPlayPause = false
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun mic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) chat.listen()
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }
}

@Composable
private fun Screen(chat: ChatViewModel, mic: () -> Unit, newChat: () -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val inChat = chat.turns.isNotEmpty()
    val micFocus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) }
    val latest = chat.turns.lastOrNull()

    LaunchedEffect(inChat, chat.listening, typing) {
        if (!chat.listening && !typing) runCatching { micFocus.requestFocus() }
    }
    // Keep the newest question at the top so its answer reads downwards.
    LaunchedEffect(chat.turns.size, latest?.answer) {
        if (inChat) list.animateScrollToItem(chat.turns.lastIndex)
    }
    ListenForAnswer(chat, mic)
    // The TV's keyboard floats over the app without saying how tall it is, so the bar steps above it.
    val density = LocalDensity.current
    val told = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val lift by animateDpAsState(if (typing) (256.dp - told).coerceAtLeast(0.dp) else 0.dp, label = "lift")
    val ring = if (inChat) Ring else Gold
    BackHandler(enabled = chat.listening || typing || inChat) {
        when {
            chat.listening -> chat.cancelListening()
            typing -> typing = false
            else -> newChat()
        }
    }
    // Declared after the one above, so while Jarvis is talking Back only silences it.
    BackHandler(enabled = chat.speaking) { chat.hush() }

    var stopFocused by remember { mutableStateOf(false) }
    // The Stop button leaves when the speech ends; do not leave the remote with nothing selected.
    LaunchedEffect(chat.speaking) {
        if (!chat.speaking && stopFocused) {
            stopFocused = false
            runCatching { micFocus.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(Night).imePadding().onPreviewKeyEvent {
        val step = when (it.key) {
            Key.DirectionUp -> -220f
            Key.DirectionDown -> 220f
            else -> return@onPreviewKeyEvent false
        }
        if (!inChat || typing || chat.listening) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) scope.launch { list.animateScrollBy(step) }
        true
    }) {
        val bar: @Composable (Modifier) -> Unit = { place ->
            Row(
                place.width(640.dp).height(64.dp).background(Surface, CircleShape).padding(start = 16.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Field(
                    hint = if (inChat) "Ask a follow-up" else "Ask Jarvis",
                    typing = typing,
                    onType = { typing = it },
                    onSend = { typing = false; chat.ask(it) },
                    modifier = Modifier.weight(1f),
                    ring = ring,
                )
                if (latest?.error != null) Pill(onClick = chat::retry) { Words("Retry", 16) }
                if (chat.speaking) Pill(
                    onClick = chat::hush,
                    modifier = Modifier.onFocusChanged { if (chat.speaking) stopFocused = it.isFocused },
                    round = true,
                    rest = Color.White.copy(alpha = 0.07f),
                ) { StopIcon(Ink.copy(alpha = 0.7f)) }
                Pill(onClick = mic, modifier = Modifier.focusRequester(micFocus), round = true, ring = ring) { MicIcon(Ink) }
                if (inChat) Pill(onClick = newChat, round = true) { Words("+", 26) }
            }
        }

        AnimatedVisibility(!inChat && !typing, enter = fadeIn(tween(500)), exit = fadeOut(tween(350)) + scaleOut(tween(350), 1.15f)) {
            Orb(chat.listening)
        }
        if (!inChat) {
            // While he listens the orb stays, and what he hears takes the place of the bar.
            if (chat.listening) Heard(chat.hearing, chat::finishListening)
            else Column(Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(40.dp, lift)), horizontalAlignment = Alignment.CenterHorizontally) {
                chat.notice?.let { Words(it, 16, Dim, Modifier.padding(bottom = 12.dp)) }
                bar(Modifier)
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = list,
                    contentPadding = PaddingValues(horizontal = 160.dp, vertical = 28.dp),
                ) {
                    itemsIndexed(chat.turns) { _, turn -> TurnView(turn) }
                }
                chat.notice?.let { Words(it, 15, Dim) }
                bar(Modifier.padding(top = 8.dp, bottom = maxOf(22.dp, lift)))
            }
        }

        if (chat.listening && inChat) Listening(chat.hearing, chat::finishListening)
    }
}

@Composable
internal fun Words(
    text: String, size: Int, color: Color = Ink, modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
) = BasicText(rich(text), modifier, style = TextStyle(
    color = color, fontSize = size.sp, lineHeight = (size * 1.5f).sp, fontWeight = weight))

private fun rich(text: String) = buildAnnotatedString {
    for ((piece, bold) in spans(text)) {
        if (bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) { append(piece) }
        else append(piece)
    }
}

/** A remote-friendly button: grows and glows when focused, clicks with the TV's own sound. */
@Composable
private fun Pill(
    onClick: () -> Unit, modifier: Modifier = Modifier, round: Boolean = false, rest: Color = Surface, ring: Color = Ring,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val grow by animateFloatAsState(if (focused && round) 1.12f else 1f, label = "grow")
    val view = LocalView.current
    Box(
        modifier
            .scale(grow)
            .shadow(if (focused) 12.dp else 0.dp, CircleShape, spotColor = ring, ambientColor = ring)
            .background(if (focused) Color(0xFF333537) else rest, CircleShape)
            .border(2.dp, if (focused) ring else Color.Transparent, CircleShape)
            .clickable(source, indication = null) {
                view.playSoundEffect(SoundEffectConstants.CLICK)
                onClick()
            }
            .height(46.dp)
            .then(if (round) Modifier.width(46.dp) else Modifier.padding(horizontal = 18.dp)),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A button until chosen, so the keyboard does not open just by passing over it. */
@Composable
private fun Field(hint: String, typing: Boolean, onType: (Boolean) -> Unit, onSend: (String) -> Unit, modifier: Modifier, ring: Color) {
    if (!typing) {
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        Box(
            modifier.height(44.dp)
                .background(if (focused) Color(0xFF333537) else Color.Transparent, CircleShape)
                .border(2.dp, if (focused) ring else Color.Transparent, CircleShape)
                .clickable(source, indication = null) { onType(true) }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Words(hint, 18, Dim) }
        return
    }
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        modifier = modifier.focusRequester(focus).padding(horizontal = 12.dp),
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 18.sp),
        cursorBrush = SolidColor(ring),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSend(text) }),
    )
}

@Composable
private fun TurnView(turn: Turn) {
    Column(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.widthIn(max = 440.dp)
                .background(Surface, RoundedCornerShape(22.dp, 4.dp, 22.dp, 22.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp)) { Words(turn.question, 18) }
        }
        Row(Modifier.padding(top = 20.dp)) {
            Spark(thinking = turn.answer == null && turn.error == null)
            Column(Modifier.padding(start = 16.dp)) {
                turn.error?.let { Words(it, 19) }
                if (turn.answer == null && turn.error == null && turn.status.isNotEmpty()) Words(turn.status, 19, Dim)
                turn.answer?.blocks?.forEachIndexed { i, block ->
                    // Paragraphs get air between them; the items of one list stay together.
                    val inList = block.marker.isNotEmpty() && turn.answer.blocks.getOrNull(i - 1)?.marker?.isNotEmpty() == true
                    val gap = if (i == 0) 0.dp else if (inList) 6.dp else 18.dp
                    Box(Modifier.padding(top = gap)) {
                        when (block.kind) {
                            Kind.HEADING -> Words(block.text, 21, weight = FontWeight.Medium)
                            Kind.TEXT -> Words(block.text, 19)
                            else -> Row {
                                Words(block.marker, 19, modifier = Modifier.width(28.dp))
                                Words(block.text, 19)
                            }
                        }
                    }
                    if (i == 0) Pictures(turn)
                }
            }
        }
    }
}

@Composable
private fun Pictures(turn: Turn) {
    if (turn.images.isEmpty()) return
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (picture in turn.images) Image(
            picture.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(176.dp, 108.dp).clip(RoundedCornerShape(14.dp)),
        )
    }
}

@Composable
private fun Spark(thinking: Boolean) {
    val pulse = if (!thinking) 1f else rememberInfiniteTransition(label = "think")
        .animateFloat(1f, 0.55f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "pulse").value
    Canvas(Modifier.padding(top = 3.dp).size(24.dp).scale(pulse)) {
        val w = size.width
        val c = w / 2
        val path = Path().apply {
            moveTo(c, 0f)
            quadraticTo(c, c, w, c)
            quadraticTo(c, c, c, w)
            quadraticTo(c, c, 0f, c)
            quadraticTo(c, c, c, 0f)
        }
        drawPath(path, Brush.linearGradient(Tint))
    }
}

@Composable
private fun StopIcon(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
    }
}

@Composable
internal fun MicIcon(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        drawRoundRect(color, Offset(9 * u, 2 * u), androidx.compose.ui.geometry.Size(6 * u, 12 * u),
            androidx.compose.ui.geometry.CornerRadius(3 * u))
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2 * u)
        drawArc(color, 0f, 180f, false, Offset(6 * u, 5 * u), androidx.compose.ui.geometry.Size(12 * u, 12 * u), style = stroke)
        drawLine(color, Offset(12 * u, 17 * u), Offset(12 * u, 21 * u), 2 * u)
    }
}

/** The landing screen's hologram, a little larger while he listens. */
@Composable
private fun Orb(listening: Boolean) {
    val grow by animateFloatAsState(if (listening) 1.08f else 1f, tween(600), label = "orb")
    val glow by animateFloatAsState(if (listening) 0.3f else 0.17f, tween(600), label = "glow")
    Box(Modifier.fillMaxSize().padding(bottom = 104.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(560.dp).background(Brush.radialGradient(listOf(Color(0xFFFF9A2E).copy(alpha = glow), Color.Transparent))))
        AndroidView(factory = { context ->
            ImageView(context).apply {
                // Decoded frame by frame as it plays, so it is never all in memory.
                val moving = ImageDecoder.decodeDrawable(ImageDecoder.createSource(resources, R.raw.orb))
                setImageDrawable(moving)
                (moving as? AnimatedImageDrawable)?.start()
            }
        }, onRelease = { (it.drawable as? AnimatedImageDrawable)?.stop() }, modifier = Modifier.size(400.dp).scale(grow))
    }
}

/** What he hears, under the orb. OK ends the listening. */
@Composable
private fun Heard(words: String, finish: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        Modifier.fillMaxSize().focusRequester(focus)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = finish)
            .padding(horizontal = 120.dp).padding(bottom = 54.dp),
        contentAlignment = Alignment.BottomCenter,
    ) { BasicText(words, style = TextStyle(color = Ink, fontSize = 24.sp, textAlign = TextAlign.Center)) }
}

@Composable
private fun Listening(heard: String, finish: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val wave = rememberInfiniteTransition(label = "listen")
        .animateFloat(1f, 1.15f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "wave").value
    Column(
        Modifier.fillMaxSize().background(Color(0xF7131314)).focusRequester(focus)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = finish)
            .padding(top = 150.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(92.dp).scale(wave).background(Brush.linearGradient(Tint), CircleShape),
            contentAlignment = Alignment.Center) { MicIcon(Color.White) }
        BasicText(heard, Modifier.padding(top = 34.dp),
            style = TextStyle(color = Ink, fontSize = 28.sp, textAlign = TextAlign.Center))
    }
}
