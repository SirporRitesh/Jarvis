package tv.aura.launcher.shelf

import android.graphics.Bitmap
import tv.aura.launcher.config.Tile

/** What an app is playing right now, as far as Android knows. */
data class MediaSnapshot(
    val packageName: String,
    val title: String,
    val subtitle: String?,
    val isPlaying: Boolean,
    val artwork: Bitmap?,
)

data class SpotlightCard(val packageName: String, val headline: String, val body: String, val artRes: Int)

sealed interface ShelfContent {
    val tile: Tile

    data class Media(override val tile: Tile, val snapshot: MediaSnapshot) : ShelfContent
    data class Spotlight(override val tile: Tile, val card: SpotlightCard) : ShelfContent
    data class Hero(override val tile: Tile) : ShelfContent
}
