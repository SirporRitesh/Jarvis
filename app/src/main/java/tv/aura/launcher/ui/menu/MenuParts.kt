package tv.aura.launcher.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.sound.dpadSounds
import tv.aura.launcher.ui.sound.withClickSound

/** A frosted-looking side panel. Layered fills only; nothing is blurred. */
@Composable
fun SidePanel(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The OK release that ends a long press arrives here without its press; it must not click.
        val pressed = remember { BooleanArray(1) }
        Box(
            Modifier.fillMaxSize().dpadSounds().onPreviewKeyEvent {
                if (it.key != Key.DirectionCenter && it.key != Key.Enter && it.key != Key.NumPadEnter) {
                    false
                } else if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) {
                    pressed[0] = true
                    false
                } else {
                    !pressed[0]
                }
            },
            contentAlignment = Alignment.CenterEnd,
        ) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier
                    .padding(end = SideMargin, top = 24.dp, bottom = 24.dp)
                    .width(300.dp)
                    .background(Color(0xF216171F), shape)
                    .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent)), shape)
                    .border(1.dp, Color(0x1FFFFFFF), shape)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, color = TextPrimary, fontSize = 18.sp, modifier = Modifier.padding(8.dp))
                content()
            }
        }
    }
}

@Composable
fun PanelItem(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = withClickSound(onClick),
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x0FFFFFFF),
            contentColor = TextPrimary,
            focusedContainerColor = Color(0xFFF2F1F7),
            focusedContentColor = Color(0xFF07080B),
            pressedContainerColor = Color(0xFFD8D7E0),
            pressedContentColor = Color(0xFF07080B),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Text(text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}
