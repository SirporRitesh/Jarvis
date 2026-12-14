package tv.aura.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.TileGap
import tv.aura.launcher.ui.backdrop.glass
import tv.aura.launcher.ui.keepsFocusSideways

/** The pinned apps on a pane of glass, centred and only as wide as they are. */
@Composable
fun Dock(tiles: List<Tile>, state: LazyListState, tile: @Composable (Tile) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        LazyRow(
            state = state,
            modifier = Modifier.testTag("dock:glass").glass(RoundedCornerShape(24.dp)).keepsFocusSideways(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            items(tiles, key = { it.app.packageName }) { tile(it) }
        }
    }
}
