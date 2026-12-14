package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.Badge
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.settings.SettingsActions
import tv.aura.launcher.ui.settings.SettingsScreen
import tv.aura.launcher.ui.settings.SettingsState

class SettingsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(
        SettingsState(
            hidden = listOf(Tile(app("yt"), "YouTube", Badge.NONE), Tile(app("z"), "Zed", Badge.NONE)),
            redirectHome = false,
            serviceEnabled = false,
            youtubeRedirect = false,
        ),
    )
    private val actions = object : SettingsActions {
        override fun unhide(pkg: String) {
            calls += "unhide $pkg"
            state = state.copy(hidden = state.hidden.filter { it.app.packageName != pkg })
        }
        override fun open(tile: Tile) { calls += "open ${tile.app.packageName}" }
        override fun setRedirectHome(on: Boolean) { calls += "home $on" }
        override fun setYoutubeRedirect(on: Boolean) { calls += "youtube $on" }
        override fun openTvSettings() { calls += "tv" }
        override fun restoreStock() { calls += "restore" }
    }

    private fun show() = rule.setContent { SettingsScreen(state, actions) }

    /** Walks down the list until the item has focus. */
    private fun goTo(tag: String) {
        repeat(12) {
            rule.waitForIdle()
            if (runCatching { rule.assertFocused(tag) }.isSuccess) return
            rule.down()
        }
        throw AssertionError("$tag was never focused")
    }

    @Test fun hiddenAppsAreListedAndCanBeOpenedOrShown() {
        show()
        rule.assertFocused("hidden:open:yt")
        rule.center()
        rule.right()
        rule.assertFocused("hidden:show:yt")
        rule.center()
        assertEquals(listOf("open yt", "unhide yt"), calls)
        rule.onNodeWithTag("hidden:open:yt").assertDoesNotExist()
        rule.assertFocused("hidden:open:z") // focus is not lost with the row
    }

    @Test fun tvSettingsRowCallsAction() {
        show()
        goTo("settings:tv")
        rule.center()
        assertEquals(listOf("tv"), calls)
    }

    @Test fun restoreStockSitsUnderAdvancedThenSystem() {
        show()
        rule.onNodeWithTag("settings:restore").assertDoesNotExist()
        goTo("settings:advanced")
        rule.center()
        rule.onNodeWithTag("settings:restore").assertDoesNotExist()
        goTo("settings:system")
        rule.center()
        goTo("settings:restore")
        rule.center()
        assertEquals(listOf("restore"), calls)
    }

    @Test fun warningShowsOnlyWhenRedirectOnAndServiceOff() {
        show()
        rule.onNodeWithTag("settings:warning").assertDoesNotExist()
        state = state.copy(redirectHome = true)
        rule.onNodeWithTag("settings:warning").assertExists()
        state = state.copy(serviceEnabled = true)
        rule.onNodeWithTag("settings:warning").assertDoesNotExist()
    }
}
