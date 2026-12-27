package tv.aura.phone

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Ink = Color(0xFFF2ECE2)
private val Dim = Color(0xFFB4AA9B)
private val Gold = Color(0xFFFFC36B)
private val Ember = Color(0xFFFF8A2B)

/** Rises from the bottom, moves with the voice, and draws back as the answer appears. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistScreen(jarvis: AssistActivity) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(jarvis.leaving) {
        if (jarvis.leaving) rise.animateTo(0f, tween(380)) else rise.animateTo(1f, spring(0.72f, 180f))
    }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(jarvis.mood) { if (jarvis.mood == Mood.LISTENING) typing = false }
    BackHandler { jarvis.leave() }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }
        .background(Brush.verticalGradient(0f to Color(0x40000000), 0.4f to Color(0xB8080605), 0.72f to Color(0xF20B0806), 1f to Color(0xFF0B0806)))
        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close Jarvis") { jarvis.leave() })

    Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 12.dp)
                .graphicsLayer { translationY = (1 - rise.value) * 420.dp.toPx(); alpha = rise.value.coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(jarvis.reply.isNotEmpty() && jarvis.heard.isNotEmpty()) {
                BasicText(jarvis.heard, Modifier.padding(bottom = 10.dp), style = TextStyle(color = Dim, fontSize = 16.sp, textAlign = TextAlign.Center))
            }
            val big = jarvis.reply.ifEmpty { jarvis.heard.ifEmpty { if (jarvis.mood == Mood.LISTENING) "Listening…" else "" } }
            // Only a new kind of line slides in; words being heard just grow.
            AnimatedContent(jarvis.reply, transitionSpec = {
                (fadeIn(tween(320)) + slideInVertically(tween(420)) { it / 3 }) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(260)) { -it / 4 })
            }, label = "words") { reply ->
                BasicText(if (reply == jarvis.reply) big else reply, Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 380.dp).verticalScroll(rememberScrollState()),
                    style = TextStyle(color = Ink, fontSize = if (big.length > 90) 20.sp else 26.sp, lineHeight = if (big.length > 90) 28.sp else 34.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center))
            }
            FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (option in jarvis.options) Chip(option) { jarvis.take(listOf(option)) }
                if (jarvis.mood == Mood.CALLING) Chip("Cancel", strong = true) { jarvis.cancelCall() }
            }
            Orb(jarvis)
            if (typing) TypeHere { typing = false; if (it.isBlank()) jarvis.leave() else jarvis.take(listOf(it)) }
            else BasicText("Type instead", Modifier.clickable { jarvis.hold(); typing = true }.padding(horizontal = 20.dp, vertical = 14.dp), style = TextStyle(color = Dim, fontSize = 14.sp))
        }
    }
}

@Composable
private fun Orb(jarvis: AssistActivity) {
    val mood = jarvis.mood
    // Large while he listens, small once there is something to read.
    val size by animateDpAsState(if (jarvis.reply.isEmpty()) 250.dp else if (mood == Mood.CALLING) 210.dp else 150.dp, spring(0.7f, Spring.StiffnessLow), label = "size")
    val loud by animateFloatAsState(when (mood) { Mood.LISTENING, Mood.CALLING -> jarvis.level; Mood.SPEAKING -> 0.35f; Mood.RESTING -> 0f }, spring(0.6f, 160f), label = "loud")
    val left = remember { Animatable(0f) }
    LaunchedEffect(mood) {
        if (mood == Mood.CALLING) { left.snapTo(1f); left.animateTo(0f, tween(AssistActivity.COUNTDOWN_MS.toInt(), easing = LinearEasing)) } else left.snapTo(0f)
    }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { val start = withFrameNanos { it }; while (true) withFrameNanos { time = (it - start) / 1e9f } }
    val path = remember { Path() }

    Box(
        Modifier.size(size + 70.dp).semantics { contentDescription = "Talk to Jarvis" }
            .clickable(remember { MutableInteractionSource() }, indication = null) { if (mood == Mood.CALLING) jarvis.cancelCall() else jarvis.listen() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val base = this.size.minDimension / 2 * 0.74f
            drawCircle(Brush.radialGradient(listOf(Ember.copy(alpha = 0.20f + 0.25f * loud), Color.Transparent), radius = this.size.minDimension / 2 * 1.0f))
            // Ribbons of light that swell with the voice.
            for (layer in 0..2) {
                val sway = 0.018f + 0.10f * loud * (1 - layer * 0.22f)
                val speed = 0.7f + layer * 0.35f
                path.reset()
                for (i in 0..95) {
                    val a = i / 96f * 2 * PI.toFloat()
                    val r = base * (1 + layer * 0.05f + 0.05f * loud + sway * (sin(3 * a + time * speed * 1.7f + layer * 2f) + 0.6f * sin(5 * a - time * speed * 2.3f + layer)))
                    val x = center.x + r * cos(a); val y = center.y + r * sin(a)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, Brush.sweepGradient(listOf(Gold.copy(alpha = 0.55f), Ember.copy(alpha = 0.10f), Gold.copy(alpha = 0.35f), Ember.copy(alpha = 0.05f), Gold.copy(alpha = 0.55f))),
                    style = Stroke((2.2f - layer * 0.5f).dp.toPx()))
            }
            if (left.value > 0f) {
                val edge = 6.dp.toPx()
                drawArc(Gold, -90f, 360f * left.value, false, Offset(edge, edge), Size(this.size.width - 2 * edge, this.size.height - 2 * edge), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        AndroidView(factory = { context ->
            ImageView(context).apply {
                val moving = ImageDecoder.decodeDrawable(ImageDecoder.createSource(resources, R.raw.orb))
                setImageDrawable(moving)
                (moving as? AnimatedImageDrawable)?.start()
            }
        }, onRelease = { (it.drawable as? AnimatedImageDrawable)?.stop() },
            modifier = Modifier.size(size * 0.92f).graphicsLayer { val s = 1 + 0.07f * loud; scaleX = s; scaleY = s })
    }
}

@Composable
private fun Chip(text: String, strong: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).background(if (strong) Gold else Color(0x1FFFC36B), CircleShape)
            .border(1.dp, Gold.copy(alpha = 0.5f), CircleShape).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = TextStyle(color = if (strong) Color(0xFF1B1206) else Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)) }
}

@Composable
private fun TypeHere(send: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().background(Color(0x1FFFFFFF), CircleShape).padding(horizontal = 22.dp, vertical = 16.dp)) {
        if (text.isEmpty()) BasicText("Ask Jarvis", style = TextStyle(color = Dim, fontSize = 17.sp))
        BasicTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
            textStyle = TextStyle(color = Ink, fontSize = 17.sp), cursorBrush = SolidColor(Gold),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { send(text) }))
    }
}
