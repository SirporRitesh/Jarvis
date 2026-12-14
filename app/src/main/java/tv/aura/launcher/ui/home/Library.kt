package tv.aura.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TileGap

/** One row of the library grid. Rows live in the home screen's LazyColumn. */
@Composable
fun <T> LibraryRow(items: List<T>, tile: @Composable (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        items.forEach { tile(it) }
    }
}
