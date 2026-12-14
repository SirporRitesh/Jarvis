package tv.aura.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
            HomeScreen(
                layout,
                onOpen = ::open,
                onSettings = ::openTvSettings,
                onEdit = { change -> lifecycleScope.launch { app.config.update(change) } },
                onAppInfo = ::openAppInfo,
            )
        }
    }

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
