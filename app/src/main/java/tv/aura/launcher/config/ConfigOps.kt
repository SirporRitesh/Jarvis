package tv.aura.launcher.config

import java.util.UUID

/*
 * currentDock is the package names visible in the Dock right now. Dock edits write it into
 * `pins` on first run. Pins of uninstalled apps are kept, so they return to their place.
 */

/** Returns null when the Dock is full. */
fun LauncherConfig.pin(pkg: String, currentDock: List<String>): LauncherConfig? {
    if (pkg !in currentDock && currentDock.size >= MAX_DOCK) return null
    val base = pins ?: currentDock
    return copy(pins = if (pkg in base) base else base + pkg, folders = folders.without(pkg))
}

fun LauncherConfig.unpin(pkg: String, currentDock: List<String>): LauncherConfig =
    copy(pins = (pins ?: currentDock) - pkg)

fun LauncherConfig.move(pkg: String, delta: Int, currentDock: List<String>): LauncherConfig {
    val from = currentDock.indexOf(pkg)
    val neighbour = currentDock.getOrNull(from + delta)
    val base = (pins ?: currentDock).toMutableList()
    if (from < 0 || neighbour == null) return copy(pins = base)
    val a = base.indexOf(pkg)
    val b = base.indexOf(neighbour)
    if (a >= 0 && b >= 0) {
        base[a] = neighbour
        base[b] = pkg
    }
    return copy(pins = base)
}

fun LauncherConfig.createFolder(pkg: String, name: String, currentDock: List<String>): LauncherConfig {
    val rest = unpin(pkg, currentDock)
    return rest.copy(folders = rest.folders.without(pkg) + Folder(UUID.randomUUID().toString(), name, listOf(pkg)))
}

fun LauncherConfig.addToFolder(pkg: String, folderId: String, currentDock: List<String>): LauncherConfig {
    if (folders.none { it.id == folderId }) return this
    val rest = unpin(pkg, currentDock)
    val moved = rest.folders.map {
        when {
            it.id != folderId -> it.copy(packages = it.packages - pkg)
            pkg in it.packages -> it
            else -> it.copy(packages = it.packages + pkg)
        }
    }
    return rest.copy(folders = moved.filter { it.packages.isNotEmpty() })
}

fun LauncherConfig.removeFromFolder(pkg: String): LauncherConfig = copy(folders = folders.without(pkg))

private fun List<Folder>.without(pkg: String): List<Folder> =
    map { it.copy(packages = it.packages - pkg) }.filter { it.packages.isNotEmpty() }

fun LauncherConfig.setHidden(pkg: String, hidden: Boolean): LauncherConfig =
    edit(pkg) { it.copy(hidden = hidden) }

/** A blank label goes back to the default name. */
fun LauncherConfig.setLabel(pkg: String, label: String?): LauncherConfig =
    edit(pkg) { it.copy(customLabel = label?.trim()?.ifEmpty { null }) }

fun LauncherConfig.setBadge(pkg: String, badge: Badge): LauncherConfig =
    edit(pkg) { it.copy(badge = badge) }

private fun LauncherConfig.edit(pkg: String, change: (Override) -> Override): LauncherConfig =
    copy(overrides = overrides + (pkg to change(overrides[pkg] ?: Override())))
