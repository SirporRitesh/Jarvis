package tv.aura.launcher.config

import tv.aura.launcher.apps.AppEntry

data class Tile(val app: AppEntry, val label: String, val badge: Badge)

data class FolderTile(val folder: Folder, val tiles: List<Tile>)

data class HomeLayout(
    val dock: List<Tile>,
    val folders: List<FolderTile>,
    val library: List<Tile>,
    val hidden: List<Tile>,
)

fun buildLayout(apps: List<AppEntry>, config: LauncherConfig): HomeLayout {
    val installed = apps.mapTo(HashSet()) { it.packageName }
    val hidden = mutableListOf<Tile>()
    val visible = LinkedHashMap<String, Tile>()
    for (app in apps) {
        val user = config.overrides[app.packageName]
        val default = defaultOverride(app.packageName, installed)
        val tile = Tile(
            app,
            label = user?.customLabel ?: default.customLabel ?: app.label,
            badge = user?.badge ?: default.badge ?: Badge.NONE,
        )
        if (user?.hidden ?: default.hidden ?: false) hidden += tile else visible[app.packageName] = tile
    }

    // remove() hands each tile out once, so an app is never shown twice.
    val dock = (config.pins ?: FIRST_RUN_DOCK).filter { it in visible }.take(MAX_DOCK).mapNotNull(visible::remove)
    val folders = config.folders
        .map { FolderTile(it, it.packages.mapNotNull(visible::remove)) }
        .filter { it.tiles.isNotEmpty() }
    return HomeLayout(dock, folders, visible.values.toList(), hidden)
}
