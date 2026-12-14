package tv.aura.launcher.ui.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The full-screen picture. [softness] runs from 0 (sharp) to 1 (blurred and dimmed). */
@Composable
fun Backdrop(softness: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val screen = IntSize(size.width.toInt(), size.height.toInt())
        val amount = softness()
        if (amount < 1f) drawImage(Wallpaper.sharp, dstSize = screen)
        if (amount > 0f) {
            drawImage(Wallpaper.soft, dstSize = screen, alpha = amount)
            drawRect(Color(0xFF0B0A18).copy(alpha = 0.35f * amount))
        }
    }
}

/** A pane of frosted glass: the blurred picture lined up with what is behind it, a tint and an edge. */
fun Modifier.glass(shape: Shape): Modifier = composed {
    var position by remember { mutableStateOf(Offset.Zero) }
    val window = LocalWindowInfo.current.containerSize
    onGloballyPositioned { position = it.positionInRoot() }
        .drawBehind {
            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
            // Clips only the pane, so a focused tile and its shadow may reach past the edge.
            clipPath(outline) {
                drawImage(
                    Wallpaper.soft,
                    dstOffset = IntOffset(-position.x.toInt(), -position.y.toInt()),
                    dstSize = window,
                )
                drawRect(Color.White.copy(alpha = 0.12f))
            }
        }
        .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
}
