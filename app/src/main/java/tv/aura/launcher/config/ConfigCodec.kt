package tv.aura.launcher.config

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun encodeConfig(c: LauncherConfig): String = json.encodeToString(c)

/** Never throws: this is the home screen, so unreadable settings mean default settings. */
fun decodeConfig(s: String?): LauncherConfig {
    if (s == null) return LauncherConfig()
    val decoded = runCatching { json.decodeFromString<LauncherConfig>(s) }.getOrNull()
    return decoded?.takeIf { it.version <= LauncherConfig().version } ?: LauncherConfig()
}
