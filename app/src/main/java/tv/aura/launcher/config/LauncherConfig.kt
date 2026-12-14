package tv.aura.launcher.config

import kotlinx.serialization.Serializable

const val TIZENTUBE = "io.gh.reisxd.tizentube.cobalt"
const val STOCK_YOUTUBE = "com.google.android.youtube.tv"
const val MAX_DOCK = 7

@Serializable
enum class Badge { NONE, DOT }

/** A null field means "use the default rule". */
@Serializable
data class Override(
    val customLabel: String? = null,
    val badge: Badge? = null,
    val hidden: Boolean? = null,
)

@Serializable
data class Folder(val id: String, val name: String, val packages: List<String>)

@Serializable
data class LauncherConfig(
    val version: Int = 1,
    val overrides: Map<String, Override> = emptyMap(),
    /** null until the user first changes the Dock. */
    val pins: List<String>? = null,
    val folders: List<Folder> = emptyList(),
    val redirectHome: Boolean = false,
    val youtubeTarget: String? = TIZENTUBE,
    val youtubeRedirect: Boolean = false,
)
