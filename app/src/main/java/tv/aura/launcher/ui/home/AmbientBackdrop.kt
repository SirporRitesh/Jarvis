package tv.aura.launcher.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.aura.launcher.apps.AppEntry
import tv.aura.launcher.shelf.pickBackdropColor
import tv.aura.launcher.ui.CanvasColor
import tv.aura.launcher.ui.tile.IconLoader
import java.util.concurrent.ConcurrentHashMap

private val swatches = ConcurrentHashMap<String, Int>()

/** The backdrop colour for [app], worked out off the main thread and remembered. */
@Composable
fun backdropColor(app: AppEntry?): Color {
    val context = LocalContext.current
    val color by produceState(Color(pickBackdropColor(null, null, null)), app) {
        val found = app?.let {
            swatches[it.packageName] ?: withContext(Dispatchers.Default) {
                IconLoader.load(context, it)?.let { art ->
                    val palette = Palette.from(art.bitmap.asAndroidBitmap()).generate()
                    pickBackdropColor(
                        palette.darkMutedSwatch?.rgb,
                        palette.mutedSwatch?.rgb,
                        palette.dominantSwatch?.rgb,
                    ).also { rgb -> swatches[it.packageName] = rgb }
                }
            }
        }
        value = Color(found ?: pickBackdropColor(null, null, null))
    }
    return color
}

/** One slow-crossfading radial gradient over the obsidian canvas. */
@Composable
fun AmbientBackdrop(color: Color, modifier: Modifier = Modifier) {
    val shown by animateColorAsState(color, tween(600), label = "backdrop")
    Canvas(modifier.fillMaxSize()) {
        drawRect(CanvasColor)
        drawRect(
            Brush.radialGradient(
                0f to shown,
                0.55f to shown.copy(alpha = 0.45f),
                1f to Color.Transparent,
                center = Offset(size.width * 0.72f, size.height * 0.18f),
                radius = size.width * 0.85f,
            ),
        )
    }
}
