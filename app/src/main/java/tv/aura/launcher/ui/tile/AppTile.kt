package tv.aura.launcher.ui.tile

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import tv.aura.launcher.config.FolderTile
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import tv.aura.launcher.config.Badge
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.Accent
import tv.aura.launcher.ui.CanvasColor
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.TileSize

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

    FocusableTile(tile.label, art?.tint ?: Accent, onClick, onLongClick, onFocused, modifier, badge = tile.badge) {
        val loaded = art
        if (loaded != null) {
            Image(loaded.bitmap, contentDescription = tile.label, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF1C1E28)), contentAlignment = Alignment.Center) {
                Text(tile.label.take(1).uppercase(), color = TextPrimary, fontSize = 32.sp)
            }
        }
    }
}

/** A folder: the first four apps as a small grid inside the same tile. */
@Composable
fun FolderTileView(
    folder: FolderTile,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    FocusableTile(folder.folder.name, Accent, onClick, onClick, onFocused, modifier) {
        Column(
            // Opaque, so the focus glow behind the tile does not show through it.
            Modifier.fillMaxSize().background(Color(0xFF262833)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            folder.tiles.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { tile ->
                        val art by produceState<TileArt?>(null, tile.app) { value = IconLoader.load(context, tile.app) }
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF1C1E28))) {
                            art?.let { Image(it.bitmap, contentDescription = null, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }
}

/** The squircle with focus physics: spring scale, tinted glow and a top-edge glass rim. */
@Composable
fun FocusableTile(
    label: String,
    tint: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Badge = Badge.NONE,
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (focused) 1.08f else 1f,
        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "tileScale",
    )
    val glow by animateFloatAsState(if (focused) 1f else 0f, label = "tileGlow")

    Column(Modifier.width(TileSize), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Top) {
        Box(
            Modifier
                .size(TileSize)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .drawBehind {
                    if (glow > 0f) {
                        // Small enough not to be cut off by the list above the Dock.
                        val radius = size.minDimension * 0.72f
                        drawCircle(
                            Brush.radialGradient(
                                0.5f to tint.copy(alpha = 0.55f * glow),
                                1f to Color.Transparent,
                                center = center.copy(y = center.y + 10.dp.toPx()),
                                radius = radius,
                            ),
                            radius = radius,
                            center = center.copy(y = center.y + 10.dp.toPx()),
                        )
                    }
                },
        ) {
            Surface(
                onClick = onClick,
                onLongClick = onLongClick,
                modifier = modifier
                    .fillMaxSize()
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onFocused()
                    },
                shape = ClickableSurfaceDefaults.shape(Squircle),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    pressedContainerColor = Color.Transparent,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.96f),
            ) {
                content()
                if (focused) {
                    Box(
                        Modifier.fillMaxSize().border(
                            1.5.dp,
                            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.4f), 0.55f to Color.Transparent),
                            Squircle,
                        ),
                    )
                }
            }
            if (badge == Badge.DOT) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        // The focused Surface raises itself; the dot has to stay above it.
                        .zIndex(1f)
                        .padding(8.dp)
                        .size(12.dp)
                        .background(Accent, CircleShape)
                        .border(2.dp, CanvasColor, CircleShape),
                )
            }
        }
        Text(
            label,
            color = TextPrimary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp).requiredWidth(128.dp).alpha(if (focused) 1f else 0f),
        )
    }
}
