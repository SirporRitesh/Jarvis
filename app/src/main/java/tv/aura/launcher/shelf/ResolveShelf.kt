package tv.aura.launcher.shelf

import tv.aura.launcher.config.Tile

/** Now playing first, then an offline card, then the app itself. */
fun resolveShelf(tile: Tile, sessions: List<MediaSnapshot>, cards: Map<String, SpotlightCard>): ShelfContent {
    val pkg = tile.app.packageName
    val playing = sessions.firstOrNull { it.packageName == pkg && it.title.isNotBlank() }
    if (playing != null) return ShelfContent.Media(tile, playing)
    return cards[pkg]?.let { ShelfContent.Spotlight(tile, it) } ?: ShelfContent.Hero(tile)
}
