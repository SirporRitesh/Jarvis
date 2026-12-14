package tv.aura.launcher.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import tv.aura.launcher.config.HomeLayout
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.MAX_DOCK
import tv.aura.launcher.config.MenuAction
import tv.aura.launcher.config.Tile
import tv.aura.launcher.config.addToFolder
import tv.aura.launcher.config.createFolder
import tv.aura.launcher.config.menuActions
import tv.aura.launcher.config.move
import tv.aura.launcher.config.pin
import tv.aura.launcher.config.removeFromFolder
import tv.aura.launcher.config.setBadge
import tv.aura.launcher.config.setHidden
import tv.aura.launcher.config.setLabel
import tv.aura.launcher.config.unpin

private enum class Page { ACTIONS, FOLDERS, EDIT, NEW_FOLDER }

private fun MenuAction.title() = when (this) {
    MenuAction.PIN -> "Pin to Dock"
    MenuAction.UNPIN -> "Unpin from Dock"
    MenuAction.MOVE_LEFT -> "Move left"
    MenuAction.MOVE_RIGHT -> "Move right"
    MenuAction.ADD_TO_FOLDER -> "Add to folder"
    MenuAction.NEW_FOLDER -> "New folder"
    MenuAction.REMOVE_FROM_FOLDER -> "Remove from folder"
    MenuAction.EDIT -> "Edit name and dot"
    MenuAction.HIDE -> "Hide app"
    MenuAction.APP_INFO -> "App info"
}

/**
 * [onEdit] receives a change to the saved configuration and [onDone] closes the menu.
 */
@Composable
fun ContextMenu(
    tile: Tile,
    layout: HomeLayout,
    onEdit: ((LauncherConfig) -> LauncherConfig) -> Unit,
    onHide: () -> Unit,
    onAppInfo: (Tile) -> Unit,
    onDone: () -> Unit,
) {
    var page by remember { mutableStateOf(Page.ACTIONS) }
    val pkg = tile.app.packageName
    val dock = layout.dock.map { it.app.packageName }
    fun apply(change: (LauncherConfig) -> LauncherConfig) {
        onEdit(change)
        onDone()
    }

    // One window for every page: a new dialog window would miss the next button press.
    val title = when (page) {
        Page.ACTIONS -> tile.label
        Page.FOLDERS -> "Add to folder"
        Page.EDIT -> "Edit ${tile.label}"
        Page.NEW_FOLDER -> "New folder"
    }
    SidePanel(title, onDone) {
        val first = remember { FocusRequester() }
        if (page == Page.ACTIONS || page == Page.FOLDERS) {
            LaunchedEffect(page) {
                withFrameNanos {}
                first.requestFocus()
            }
        }
        fun itemModifier(index: Int) = if (index == 0) Modifier.focusRequester(first) else Modifier

        when (page) {
            Page.ACTIONS -> remember { menuActions(tile, layout) }.forEachIndexed { index, action ->
                PanelItem(
                    action.title(),
                    onClick = {
                        when (action) {
                            MenuAction.PIN -> apply { if (dock.size < MAX_DOCK) it.pin(pkg, dock) ?: it else it }
                            MenuAction.UNPIN -> apply { it.unpin(pkg, dock) }
                            MenuAction.MOVE_LEFT -> apply { it.move(pkg, -1, dock) }
                            MenuAction.MOVE_RIGHT -> apply { it.move(pkg, 1, dock) }
                            MenuAction.REMOVE_FROM_FOLDER -> apply { it.removeFromFolder(pkg) }
                            MenuAction.HIDE -> {
                                onHide()
                                apply { it.setHidden(pkg, true) }
                            }
                            MenuAction.APP_INFO -> {
                                onDone()
                                onAppInfo(tile)
                            }
                            MenuAction.ADD_TO_FOLDER -> page = Page.FOLDERS
                            MenuAction.NEW_FOLDER -> page = Page.NEW_FOLDER
                            MenuAction.EDIT -> page = Page.EDIT
                        }
                    },
                    modifier = itemModifier(index).testTag("menu:${action.name}"),
                )
            }

            Page.FOLDERS -> layout.folders
                .filter { folder -> folder.tiles.none { it.app.packageName == pkg } }
                .forEachIndexed { index, folder ->
                    PanelItem(
                        folder.folder.name,
                        onClick = { apply { it.addToFolder(pkg, folder.folder.id, dock) } },
                        modifier = itemModifier(index).testTag("pick:${folder.folder.name}"),
                    )
                }

            Page.EDIT -> EditLabelFields(
                initialName = tile.label,
                badge = tile.badge,
                onSave = { name, badge ->
                    apply {
                        var next = it
                        // Save only what changed, so untouched fields keep following the defaults.
                        if (name != tile.label) next = next.setLabel(pkg, name)
                        if (badge != null && badge != tile.badge) next = next.setBadge(pkg, badge)
                        next
                    }
                },
            )

            Page.NEW_FOLDER -> EditLabelFields(
                initialName = "Folder",
                badge = null,
                onSave = { name, _ -> apply { it.createFolder(pkg, name.trim().ifEmpty { "Folder" }, dock) } },
            )
        }
    }
}
