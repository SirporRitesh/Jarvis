package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen

class HomeScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app("d1"), app("d2"), app("d3")) + (10..39).map { app("lib$it") }
    private val layout = buildLayout(apps, LauncherConfig(pins = listOf("d1", "d2", "d3")))
    private val opened = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            HomeScreen(layout, onOpen = { opened += it.app.packageName }, onSettings = {})
        }
    }

    @Test fun firstDockTileHasFocusOnStart() {
        show()
        rule.assertFocused("tile:d1")
    }

    @Test fun dpadDownReachesLibrary() {
        show()
        rule.down()
        rule.assertFocused("tile:lib10")
    }

    @Test fun dpadUpFromDockReachesSettingsButton() {
        show()
        rule.up()
        rule.assertFocused("shelf:open")
        rule.up()
        rule.assertFocused("settings")
    }

    @Test fun backScrollsToTopAndDoesNotFinishActivity() {
        show()
        repeat(4) { rule.down() }
        rule.back()
        rule.assertFocused("tile:d1")
        rule.back()
        rule.assertFocused("tile:d1")
        assertFalse(rule.activity.isFinishing)
    }

    @Test fun centerClickCallsOnOpen() {
        show()
        rule.right()
        rule.center()
        assertEquals(listOf("d2"), opened)
    }

    @Test fun returningFromAnAppRestoresTheFocusedTile() {
        val restorer = StateRestorationTester(rule)
        restorer.setContent { HomeScreen(layout, onOpen = {}, onSettings = {}) }
        rule.right()
        rule.right()
        restorer.emulateSavedInstanceStateRestore()
        rule.assertFocused("tile:d3")
    }
}
