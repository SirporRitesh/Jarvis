package tv.aura.launcher.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import tv.aura.launcher.config.FolderTile
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.TileGap
import tv.aura.launcher.ui.onMenuKey
import tv.aura.launcher.ui.sound.dpadSounds
import tv.aura.launcher.ui.tile.AppTile

private const val COLUMNS = 4

@Composable
fun FolderOverlay(folder: FolderTile, onOpen: (Tile) -> Unit, onMenu: (Tile) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val keys = folder.tiles.map { it.app.packageName }
        val requesters = remember { HashMap<String, FocusRequester>() }
        var focused by remember { mutableStateOf<String?>(null) }
        var previous by remember { mutableStateOf(keys) }

        // First focus, and a neighbour when the focused app leaves the folder.
        LaunchedEffect(keys) {
            if (keys.isEmpty()) return@LaunchedEffect
            val target = focused?.takeIf { it in keys }
                ?: keys[previous.indexOf(focused).coerceIn(0, keys.lastIndex)]
            previous = keys
            withFrameNanos {}
            runCatching { requesters[target]?.requestFocus() }
        }

        Box(Modifier.fillMaxSize().dpadSounds(), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(32.dp)
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .background(Color(0xF216171F), shape)
                    .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent)), shape)
                    .border(1.dp, Color(0x1FFFFFFF), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 36.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(folder.folder.name, color = TextPrimary, fontSize = 20.sp, modifier = Modifier.padding(bottom = 8.dp))
                folder.tiles.chunked(COLUMNS).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        row.forEach { tile ->
                            val pkg = tile.app.packageName
                            key(pkg) {
                                AppTile(
                                    tile,
                                    onClick = { onOpen(tile) },
                                    onLongClick = { onMenu(tile) },
                                    onFocused = { focused = pkg },
                                    modifier = Modifier
                                        .focusRequester(requesters.getOrPut(pkg) { FocusRequester() })
                                        .testTag("tile:$pkg")
                                        .onMenuKey { onMenu(tile) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
