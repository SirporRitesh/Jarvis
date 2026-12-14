package tv.aura.launcher.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.backdrop.Backdrop
import tv.aura.launcher.ui.sound.dpadSounds
import tv.aura.launcher.ui.SideMargin
import tv.aura.launcher.ui.TextDim
import tv.aura.launcher.ui.TextPrimary
import tv.aura.launcher.ui.TopMargin
import tv.aura.launcher.ui.menu.PanelItem

data class SettingsState(
    val hidden: List<Tile>,
    val redirectHome: Boolean,
    val serviceEnabled: Boolean,
    val youtubeRedirect: Boolean,
)

interface SettingsActions {
    fun unhide(pkg: String)
    fun open(tile: Tile)
    fun setRedirectHome(on: Boolean)
    fun setYoutubeRedirect(on: Boolean)
    fun openTvSettings()
    fun restoreStock()
}

@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions, modifier: Modifier = Modifier) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    var system by rememberSaveable { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    // Focus the top row on entry, and again when showing an app removes the row that had focus.
    LaunchedEffect(state.hidden.map { it.app.packageName }) {
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }

    Box {
    Backdrop { 1f }
    Column(
        modifier
            .fillMaxSize()
            .dpadSounds()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SideMargin, vertical = TopMargin),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Settings", color = TextPrimary, fontSize = 28.sp)

            Section("Hidden apps")
            if (state.hidden.isEmpty()) Text("No hidden apps", color = TextDim, fontSize = 14.sp)
            state.hidden.forEachIndexed { index, tile ->
                val pkg = tile.app.packageName
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PanelItem(
                        "Open ${tile.label}",
                        onClick = { actions.open(tile) },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                            .testTag("hidden:open:$pkg"),
                    )
                    PanelItem("Show", { actions.unhide(pkg) }, Modifier.width(100.dp).testTag("hidden:show:$pkg"))
                }
            }

            Section("Remote buttons")
            PanelItem(
                "Home opens Aura: ${onOff(state.redirectHome)}",
                onClick = { actions.setRedirectHome(!state.redirectHome) },
                modifier = Modifier
                    .then(if (state.hidden.isEmpty()) Modifier.focusRequester(first) else Modifier)
                    .testTag("settings:home"),
            )
            if (state.redirectHome && !state.serviceEnabled) {
                Text(
                    "The Aura accessibility service is off, so Home still opens Google TV.",
                    color = androidx.compose.ui.graphics.Color(0xFFF2B866),
                    fontSize = 13.sp,
                    modifier = Modifier.testTag("settings:warning"),
                )
            }
            PanelItem(
                "YouTube button redirect: ${onOff(state.youtubeRedirect)}",
                onClick = { actions.setYoutubeRedirect(!state.youtubeRedirect) },
                modifier = Modifier.testTag("settings:youtube"),
            )

            Section("TV")
            PanelItem("TV settings", { actions.openTvSettings() }, Modifier.testTag("settings:tv"))
            PanelItem("Advanced", { advanced = !advanced }, Modifier.testTag("settings:advanced"))
            if (advanced) {
                PanelItem("System", { system = !system }, Modifier.padding(start = 20.dp).testTag("settings:system"))
                if (system) {
                    PanelItem(
                        "Restore Stock Google TV",
                        onClick = { actions.restoreStock() },
                        modifier = Modifier.padding(start = 40.dp).testTag("settings:restore"),
                    )
                }
            }
        }
    }
    }
}

private fun onOff(on: Boolean) = if (on) "on" else "off"

@Composable
private fun Section(title: String) {
    Text(title, color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp))
}
