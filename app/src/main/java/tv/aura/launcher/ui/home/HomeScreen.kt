package tv.aura.launcher.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.aura.launcher.config.HomeLayout
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.CanvasColor
import tv.aura.launcher.ui.TILES_PER_ROW
import tv.aura.launcher.ui.tile.AppTile

@Composable
fun HomeScreen(
    layout: HomeLayout,
    onOpen: (Tile) -> Unit,
    onMenu: (Tile) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(layout) { layout.library.chunked(TILES_PER_ROW) }
    val dockKeys = layout.dock.map { it.app.packageName }
    val keys = dockKeys + layout.library.map { it.app.packageName }

    val requesters = remember { HashMap<String, FocusRequester>() }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Read before anything can take focus, so a recreated screen goes back where it was.
    val restoreKey = remember { focusedKey }
    val listState = rememberLazyListState()
    val dockState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }

    suspend fun focus(key: String) {
        val row = rows.indexOfFirst { row -> row.any { it.app.packageName == key } }
        if (row >= 0) listState.scrollToItem(row + 1) else listState.scrollToItem(0)
        withFrameNanos {}
        runCatching { requesters[key]?.requestFocus() }
    }

    // Apps load after the first frame, so wait until there is something to focus.
    LaunchedEffect(keys.isNotEmpty()) {
        val target = restoreKey?.takeIf { it in keys } ?: keys.firstOrNull() ?: return@LaunchedEffect
        focus(target)
    }

    BackHandler {
        scope.launch {
            dockState.scrollToItem(0)
            keys.firstOrNull()?.let { focus(it) }
        }
    }

    val appTile: @Composable (Tile) -> Unit = { tile ->
        val key = tile.app.packageName
        key(key) {
            AppTile(
                tile,
                onClick = { onOpen(tile) },
                onLongClick = { onMenu(tile) },
                onFocused = { focusedKey = key },
                modifier = Modifier.focusRequester(requester(key)).testTag("tile:$key"),
            )
        }
    }

    Column(modifier.fillMaxSize().background(CanvasColor)) {
        StatusBar(onSettings)
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item(key = "dock") { Dock(layout.dock, dockState, appTile) }
            itemsIndexed(rows, key = { _, row -> row.first().app.packageName }) { _, row ->
                LibraryRow(row, appTile)
            }
        }
    }
}
