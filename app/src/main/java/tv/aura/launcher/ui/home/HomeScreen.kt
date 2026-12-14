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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.aura.launcher.config.HomeLayout
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.CanvasColor
import tv.aura.launcher.ui.TILES_PER_ROW
import tv.aura.launcher.ui.menu.ContextMenu
import tv.aura.launcher.ui.tile.AppTile

@Composable
fun HomeScreen(
    layout: HomeLayout,
    onOpen: (Tile) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((LauncherConfig) -> LauncherConfig) -> Unit = {},
    onAppInfo: (Tile) -> Unit = {},
) {
    val rows = remember(layout) { layout.library.chunked(TILES_PER_ROW) }
    val dockKeys = layout.dock.map { it.app.packageName }
    val keys = dockKeys + layout.library.map { it.app.packageName }

    val requesters = remember { HashMap<String, FocusRequester>() }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Where focus belongs after the layout changes or the screen is recreated. Read before anything
    // can take focus; forgotten as soon as the user moves.
    var pendingKey by remember { mutableStateOf(focusedKey) }
    var previousKeys by remember { mutableStateOf(keys) }
    var menuKey by remember { mutableStateOf<String?>(null) }
    val menuTile = (layout.dock + layout.folders.flatMap { it.tiles } + layout.library)
        .firstOrNull { it.app.packageName == menuKey }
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

    // Also the first focus: apps load after the first frame.
    LaunchedEffect(keys, menuTile == null) {
        if (menuTile != null || keys.isEmpty()) return@LaunchedEffect
        val wanted = pendingKey ?: focusedKey
        // A tile that vanished hands focus to whatever now sits in its place.
        val target = wanted?.takeIf { it in keys }
            ?: keys[previousKeys.indexOf(wanted).coerceIn(0, keys.lastIndex)]
        previousKeys = keys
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
                onLongClick = { menuKey = key },
                onFocused = { focusedKey = key },
                modifier = Modifier
                    .focusRequester(requester(key))
                    .testTag("tile:$key")
                    .onKeyEvent {
                        if (it.key != Key.Menu) return@onKeyEvent false
                        if (it.type == KeyEventType.KeyUp) menuKey = key
                        true
                    },
            )
        }
    }

    Column(
        modifier.fillMaxSize().background(CanvasColor).onPreviewKeyEvent {
            if (it.key in DIRECTIONS) pendingKey = null
            false
        },
    ) {
        StatusBar(onSettings)
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item(key = "dock") { Dock(layout.dock, dockState, appTile) }
            itemsIndexed(rows, key = { _, row -> row.first().app.packageName }) { _, row ->
                LibraryRow(row, appTile)
            }
        }
    }

    menuTile?.let { tile ->
        key(tile.app.packageName) {
            ContextMenu(
                tile = tile,
                layout = layout,
                onEdit = { change ->
                    if (pendingKey == null) pendingKey = tile.app.packageName
                    onEdit(change)
                },
                onHide = {
                    val index = keys.indexOf(tile.app.packageName)
                    pendingKey = keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1)
                },
                onAppInfo = onAppInfo,
                onDone = { menuKey = null },
            )
        }
    }
}

private val DIRECTIONS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
