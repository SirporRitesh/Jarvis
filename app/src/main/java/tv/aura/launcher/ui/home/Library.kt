package tv.aura.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.aura.launcher.ui.TILES_PER_ROW
import tv.aura.launcher.ui.TileWidth
import tv.aura.launcher.ui.keepsFocusSideways
import tv.aura.launcher.ui.TileGap

/** One row of the library grid. Rows live in the home screen's LazyColumn. */
@Composable
fun <T> LibraryRow(items: List<T>, centred: Boolean, tile: @Composable (T) -> Unit) {
    // Centred as a full grid, so a short last row still lines up on the left. A lone row
    // is centred as it is, to sit under the Dock.
    val columns = if (centred) items.size else TILES_PER_ROW
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.width(TileWidth * columns + TileGap * (columns - 1)).keepsFocusSideways(),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            items.forEach { tile(it) }
        }
    }
}
