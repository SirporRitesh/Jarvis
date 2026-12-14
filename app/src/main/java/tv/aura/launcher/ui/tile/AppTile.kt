package tv.aura.launcher.ui.tile

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import tv.aura.launcher.config.Badge
import tv.aura.launcher.config.FolderTile
import tv.aura.launcher.config.TIZENTUBE
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.Accent
import tv.aura.launcher.ui.CanvasColor
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.TileCorner
import tv.aura.launcher.ui.TileHeight
import tv.aura.launcher.ui.TileWidth
import tv.aura.launcher.ui.sound.withClickSound

private val TileShape = RoundedCornerShape(TileCorner)
private val PlateColor = Color(0xFF262833)

@Composable
fun AppTile(
    tile: Tile,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val art by produceState<TileArt?>(null, tile.app) { value = IconLoader.load(context, tile.app) }

    FocusableTile(tile.label, onClick, onLongClick, onFocused, modifier, badge = tile.badge) {
        val loaded = art
        when {
            // Our own card: the app's artwork does not carry the name the family knows it by.
            tile.app.packageName == TIZENTUBE -> Wordmark(tile.label)
            loaded != null -> Image(loaded.bitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
            else -> Box(Modifier.fillMaxSize().background(PlateColor), contentAlignment = Alignment.Center) {
                Text(tile.label.take(1).uppercase(), color = TextPrimary, fontSize = 24.sp)
            }
        }
    }
}

@Composable
private fun Wordmark(text: String) {
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2B2D3A), Color(0xFF14151D)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A folder: the first four apps as small cards on one card. Its name shows when it is opened. */
@Composable
fun FolderTileView(
    folder: FolderTile,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Long press opens the folder too, silently.
    FocusableTile(folder.folder.name, onClick, onClick, onFocused, modifier) {
        Column(
            Modifier.fillMaxSize().background(PlateColor),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            folder.tiles.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEach { tile ->
                        val art by produceState<TileArt?>(null, tile.app) { value = IconLoader.load(context, tile.app) }
                        Box(Modifier.size(42.dp, 24.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF14151D))) {
                            art?.let { Image(it.bitmap, contentDescription = null, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }
}

/** A wide card. Only the focused one grows, gently, with a shadow and a light rim. */
@Composable
fun FocusableTile(
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Badge = Badge.NONE,
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(
        if (focused) 1f else 0f,
        tween(260, easing = FastOutSlowInEasing),
        label = "tileLift",
    )

    Box(
        Modifier
            .size(TileWidth, TileHeight)
            // The grown tile draws over its neighbours.
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = 1f + 0.15f * lift
                scaleY = 1f + 0.15f * lift
            }
            .shadow(8.dp * lift, TileShape, clip = false),
    ) {
        Surface(
            onClick = withClickSound(onClick),
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxSize()
                .semantics { contentDescription = label }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(TileShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                pressedContainerColor = Color.Transparent,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.96f),
        ) {
            content()
            Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.55f * lift), TileShape))
        }
        if (badge == Badge.DOT) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    // The focused Surface raises itself; the dot has to stay above it.
                    .zIndex(1f)
                    .padding(6.dp)
                    .size(9.dp)
                    .background(Accent, CircleShape)
                    .border(1.5.dp, CanvasColor, CircleShape),
            )
        }
    }
}
