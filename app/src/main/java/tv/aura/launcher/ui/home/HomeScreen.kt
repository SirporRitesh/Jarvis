package tv.aura.launcher.ui.home

import androidx.activity.compose.BackHandler
import tv.aura.launcher.shelf.resolveShelf
import tv.aura.launcher.shelf.SpotlightCard
import tv.aura.launcher.shelf.MediaSnapshot
import kotlinx.coroutines.delay
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.aura.launcher.config.FolderTile
import tv.aura.launcher.config.HomeLayout
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.TILES_PER_ROW
import tv.aura.launcher.ui.menu.ContextMenu
import tv.aura.launcher.ui.menu.FolderOverlay
import tv.aura.launcher.ui.onMenuKey
import tv.aura.launcher.ui.tile.AppTile
import tv.aura.launcher.ui.tile.FolderTileView

/** One cell of the library grid: folders come first, then loose apps. */
private sealed interface Cell {
    val focusKey: String

    data class App(val tile: Tile) : Cell {
        override val focusKey get() = tile.app.packageName
    }

    data class Group(val folder: FolderTile) : Cell {
        override val focusKey get() = folderKey(folder.folder.id)
    }
}

private fun folderKey(id: String) = "folder:$id"

private val DIRECTIONS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

@Composable
fun HomeScreen(
    layout: HomeLayout,
    onOpen: (Tile) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((LauncherConfig) -> LauncherConfig) -> Unit = {},
    onAppInfo: (Tile) -> Unit = {},
    sessions: List<MediaSnapshot> = emptyList(),
    cards: Map<String, SpotlightCard> = emptyMap(),
) {
    val rows = remember(layout) {
        (layout.folders.map { Cell.Group(it) } + layout.library.map { Cell.App(it) }).chunked(TILES_PER_ROW)
    }
    val keys = layout.dock.map { it.app.packageName } + rows.flatten().map { it.focusKey }

    val requesters = remember { HashMap<String, FocusRequester>() }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Where focus belongs after the layout changes or the screen is recreated. Read before anything
    // can take focus; forgotten as soon as the user moves.
    var pendingKey by remember { mutableStateOf(focusedKey) }
    var previousKeys by remember { mutableStateOf(keys) }
    var menuKey by remember { mutableStateOf<String?>(null) }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    val openFolder = layout.folders.firstOrNull { it.folder.id == folderId }
    val menuTile = (layout.dock + layout.folders.flatMap { it.tiles } + layout.library)
        .firstOrNull { it.app.packageName == menuKey }
    val covered = menuTile != null || openFolder != null

    val listState = rememberLazyListState()
    val dockState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }

    suspend fun focus(key: String) {
        val row = rows.indexOfFirst { row -> row.any { it.focusKey == key } }
        if (row >= 0) listState.scrollToItem(row + 1) else listState.scrollToItem(0)
        withFrameNanos {}
        runCatching { requesters[key]?.requestFocus() }
    }

    // Also the first focus: apps load after the first frame.
    LaunchedEffect(keys, covered) {
        if (covered || keys.isEmpty()) return@LaunchedEffect
        val wanted = pendingKey ?: focusedKey
        // An app moved into a folder hands focus to the folder; one that vanished, to whatever
        // now sits in its place.
        val target = wanted?.takeIf { it in keys }
            ?: layout.folders.firstOrNull { f -> f.tiles.any { it.app.packageName == wanted } }
                ?.let { folderKey(it.folder.id) }
            ?: keys[previousKeys.indexOf(wanted).coerceIn(0, keys.lastIndex)]
        previousKeys = keys
        focus(target)
    }

    // The shelf follows the Dock, a beat behind, so scrubbing along it does not flicker.
    var dockKey by rememberSaveable { mutableStateOf<String?>(null) }
    var shelfKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(dockKey) {
        if (shelfKey != null) delay(250)
        shelfKey = dockKey
    }
    val shelfTile = layout.dock.firstOrNull { it.app.packageName == shelfKey } ?: layout.dock.firstOrNull()
    val inLibrary = focusedKey != null && layout.dock.none { it.app.packageName == focusedKey }

    // The backdrop takes its colour from whatever app has focus, after the same short pause.
    var backdropKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedKey) {
        delay(250)
        backdropKey = focusedKey
    }
    val backdropApp = (layout.dock + layout.library).firstOrNull { it.app.packageName == backdropKey }?.app

    BackHandler {
        // Back is a move by the user too: an earlier hide or edit must not pull focus later.
        pendingKey = null
        scope.launch {
            dockState.scrollToItem(0)
            keys.firstOrNull()?.let { focus(it) }
        }
    }

    fun cellModifier(key: String) = Modifier.focusRequester(requester(key))

    val appTile: @Composable (Tile) -> Unit = { tile ->
        val pkg = tile.app.packageName
        key(pkg) {
            AppTile(
                tile,
                onClick = { onOpen(tile) },
                onLongClick = { menuKey = pkg },
                onFocused = {
                    focusedKey = pkg
                    if (layout.dock.any { it.app.packageName == pkg }) dockKey = pkg
                },
                modifier = cellModifier(pkg).testTag("tile:$pkg").onMenuKey { menuKey = pkg },
            )
        }
    }

    Box {
        AmbientBackdrop(backdropColor(backdropApp))
        Column(
            modifier.fillMaxSize().onPreviewKeyEvent {
                if (it.key in DIRECTIONS) pendingKey = null
                false
            },
        ) {
            StatusBar(onSettings)
            AnimatedVisibility(
                visible = shelfTile != null && !inLibrary,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                // Kept while collapsing, when there may no longer be a Dock app to describe.
                var last by remember { mutableStateOf(shelfTile) }
                if (shelfTile != null) last = shelfTile
                last?.let { TopShelf(resolveShelf(it, sessions, cards), onOpen, onAppInfo) }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                item(key = "dock") { Dock(layout.dock, dockState, appTile) }
                itemsIndexed(rows, key = { _, row -> row.first().focusKey }) { _, row ->
                    LibraryRow(row) { cell ->
                        when (cell) {
                            is Cell.App -> appTile(cell.tile)
                            is Cell.Group -> key(cell.focusKey) {
                                FolderTileView(
                                    cell.folder,
                                    onClick = { folderId = cell.folder.folder.id },
                                    onFocused = { focusedKey = cell.focusKey },
                                    modifier = cellModifier(cell.focusKey).testTag(cell.focusKey),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    openFolder?.let { folder ->
        FolderOverlay(
            folder,
            onOpen = onOpen,
            onMenu = { menuKey = it.app.packageName },
            onDismiss = {
                pendingKey = folderKey(folder.folder.id)
                folderId = null
            },
        )
    }

    menuTile?.let { tile ->
        val pkg = tile.app.packageName
        key(pkg) {
            ContextMenu(
                tile = tile,
                layout = layout,
                onEdit = { change ->
                    if (pendingKey == null || openFolder != null) pendingKey = pkg
                    onEdit(change)
                },
                onHide = {
                    val index = keys.indexOf(pkg)
                    if (index >= 0) pendingKey = keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1)
                },
                onAppInfo = onAppInfo,
                onDone = { menuKey = null },
            )
        }
    }
}
