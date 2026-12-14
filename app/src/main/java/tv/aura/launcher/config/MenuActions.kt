package tv.aura.launcher.config

enum class MenuAction { PIN, UNPIN, MOVE_LEFT, MOVE_RIGHT, ADD_TO_FOLDER, NEW_FOLDER, REMOVE_FROM_FOLDER, EDIT, HIDE, APP_INFO }

/** The long-press choices that make sense for this tile where it is now. */
fun menuActions(tile: Tile, layout: HomeLayout): List<MenuAction> {
    val pkg = tile.app.packageName
    val dockIndex = layout.dock.indexOfFirst { it.app.packageName == pkg }
    val folder = layout.folders.firstOrNull { f -> f.tiles.any { it.app.packageName == pkg } }
    return buildList {
        if (dockIndex >= 0) {
            add(MenuAction.UNPIN)
            if (dockIndex > 0) add(MenuAction.MOVE_LEFT)
            if (dockIndex < layout.dock.lastIndex) add(MenuAction.MOVE_RIGHT)
        } else if (layout.dock.size < MAX_DOCK) {
            add(MenuAction.PIN)
        }
        if (folder != null) add(MenuAction.REMOVE_FROM_FOLDER)
        if (layout.folders.any { it !== folder }) add(MenuAction.ADD_TO_FOLDER)
        add(MenuAction.NEW_FOLDER)
        add(MenuAction.EDIT)
        add(MenuAction.HIDE)
        add(MenuAction.APP_INFO)
    }
}
