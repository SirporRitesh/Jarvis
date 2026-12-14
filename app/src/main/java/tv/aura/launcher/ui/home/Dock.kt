package tv.aura.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TileGap

@Composable
fun Dock(tiles: List<Tile>, state: LazyListState, tile: @Composable (Tile) -> Unit) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = SideMargin, end = SideMargin, top = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        items(tiles, key = { it.app.packageName }) { tile(it) }
    }
}
