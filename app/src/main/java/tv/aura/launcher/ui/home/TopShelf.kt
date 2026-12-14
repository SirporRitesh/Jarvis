package tv.aura.launcher.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import tv.aura.launcher.config.Tile
import tv.aura.launcher.shelf.ShelfContent
import tv.aura.launcher.ui.Accent
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.tile.IconLoader
import tv.aura.launcher.ui.tile.Squircle
import tv.aura.launcher.ui.tile.TileArt

val ShelfHeight = 227.dp

@Composable
fun TopShelf(content: ShelfContent, onOpen: (Tile) -> Unit, onAppInfo: (Tile) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val art by produceState<Pair<Tile, TileArt?>?>(null, content.tile.app) {
        value = content.tile to IconLoader.load(context, content.tile.app)
    }
    val own = art?.takeIf { it.first.app == content.tile.app }?.second
    val tint = own?.tint ?: Accent

    Box(modifier.fillMaxWidth().height(ShelfHeight).padding(horizontal = SideMargin, vertical = 10.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0x0DFFFFFF))
                .background(
                    Brush.horizontalGradient(0f to tint.copy(alpha = 0.04f), 1f to tint.copy(alpha = 0.30f)),
                ),
        ) {
            when (content) {
                is ShelfContent.Media -> content.snapshot.artwork?.let {
                    Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.45f)
                }
                is ShelfContent.Spotlight -> if (content.card.artRes != 0) {
                    Image(painterResource(content.card.artRes), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                is ShelfContent.Hero -> Unit
            }
            Crossfade(own, animationSpec = tween(300), label = "shelfArt", modifier = Modifier.align(Alignment.CenterEnd)) {
                Box(Modifier.padding(end = 48.dp).size(132.dp)) {
                    if (it != null) Image(it.bitmap, null, Modifier.fillMaxSize().clip(Squircle))
                }
            }
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 32.dp).widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val (eyebrow, title, body) = when (content) {
                    is ShelfContent.Media -> Triple(
                        if (content.snapshot.isPlaying) "Now playing on ${content.tile.label}" else "Paused on ${content.tile.label}",
                        content.snapshot.title,
                        content.snapshot.subtitle,
                    )
                    is ShelfContent.Spotlight -> Triple(content.tile.label, content.card.headline, content.card.body)
                    is ShelfContent.Hero -> Triple("App", content.tile.label, null)
                }
                Text(eyebrow, color = TextPrimary.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1)
                Text(
                    title,
                    color = TextPrimary,
                    fontSize = 32.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("shelf:title"),
                )
                body?.let { Text(it, color = TextPrimary.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ShelfButton("Open", { onOpen(content.tile) }, Modifier.testTag("shelf:open"))
                    ShelfButton("App info", { onAppInfo(content.tile) }, Modifier.testTag("shelf:info"))
                }
            }
        }
    }
}

@Composable
private fun ShelfButton(text: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x1FFFFFFF),
            contentColor = TextPrimary,
            focusedContainerColor = Color(0xFFF2F1F7),
            focusedContentColor = Color(0xFF07080B),
            pressedContainerColor = Color(0xFFD8D7E0),
            pressedContentColor = Color(0xFF07080B),
        ),
    ) {
        Text(text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    }
}
