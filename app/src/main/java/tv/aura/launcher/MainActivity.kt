package tv.aura.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import tv.aura.launcher.ui.settings.SettingsState
import tv.aura.launcher.ui.settings.SettingsScreen
import tv.aura.launcher.ui.settings.SettingsActions
import tv.aura.launcher.config.setHidden
import tv.aura.launcher.config.LauncherConfig
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tv.aura.launcher.config.HomeLayout
import tv.aura.launcher.config.Tile
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.FadeIn
import tv.aura.launcher.ui.home.HomeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AuraApp
        setContent {
            val apps by app.apps.apps.collectAsStateWithLifecycle()
            // null until read, so the first-run Dock never flashes over a saved one.
            val config by app.config.config.collectAsStateWithLifecycle(null)
            val layout = remember(apps, config) {
                config?.let { buildLayout(apps, it) } ?: HomeLayout(emptyList(), emptyList(), emptyList(), emptyList())
            }
            fun edit(change: (LauncherConfig) -> LauncherConfig) {
                lifecycleScope.launch { app.config.update(change) }
            }
            var inSettings by rememberSaveable { mutableStateOf(false) }
            // Keeps the home screen's focus and scroll while Settings is open.
            val screens = rememberSaveableStateHolder()
            screens.SaveableStateProvider(if (inSettings) "settings" else "home") {
                FadeIn {
                    if (inSettings) {
                        BackHandler { inSettings = false }
                        SettingsScreen(
                            SettingsState(
                                hidden = layout.hidden,
                                redirectHome = config?.redirectHome == true,
                                serviceEnabled = false,
                                youtubeRedirect = config?.youtubeRedirect == true,
                            ),
                            object : SettingsActions {
                                override fun unhide(pkg: String) = edit { it.setHidden(pkg, false) }
                                override fun open(tile: Tile) = this@MainActivity.open(tile)
                                override fun setRedirectHome(on: Boolean) = edit { it.copy(redirectHome = on) }
                                override fun setYoutubeRedirect(on: Boolean) = edit { it.copy(youtubeRedirect = on) }
                                override fun openTvSettings() = this@MainActivity.openTvSettings()
                                override fun restoreStock() = notReady()
                            },
                        )
                    } else {
                        HomeScreen(
                            layout,
                            onOpen = ::open,
                            onSettings = { inSettings = true },
                            onEdit = ::edit,
                            onAppInfo = ::openAppInfo,
                        )
                    }
                }
            }
        }
    }

    // The Home button service arrives in a later step.
    private fun notReady() =
        Toast.makeText(this, "Not active yet: Google TV is still your home screen", Toast.LENGTH_LONG).show()

    private fun open(tile: Tile) = start(
        Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(tile.app.packageName, tile.app.activityName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    private fun openAppInfo(tile: Tile) = start(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", tile.app.packageName, null)),
    )

    private fun openTvSettings() = start(Intent(Settings.ACTION_SETTINGS))

    /** A home screen must survive an app that has vanished or refuses to start. */
    private fun start(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show()
        }
    }
}
