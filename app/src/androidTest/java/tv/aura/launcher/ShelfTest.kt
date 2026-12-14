package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen

class ShelfTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app("d1", "Alpha"), app("d2", "Bravo"), app("lib1"))
    private val opened = mutableListOf<String>()

    private fun show(vararg pins: String) {
        rule.setContent {
            HomeScreen(
                buildLayout(apps, LauncherConfig(pins = pins.toList())),
                onOpen = { opened += it.app.packageName },
                onSettings = {},
            )
        }
    }

    private fun awaitTitle(text: String) = rule.waitUntil(3_000) {
        runCatching { rule.onNodeWithTag("shelf:title").assertTextEquals(text) }.isSuccess
    }

    @Test fun shelfFollowsTheFocusedDockApp() {
        show("d1", "d2")
        awaitTitle("Alpha")
        rule.right()
        awaitTitle("Bravo")
    }

    @Test fun shelfCollapsesInTheLibraryAndReturns() {
        show("d1", "d2")
        rule.down()
        rule.assertFocused("tile:lib1")
        rule.onNodeWithTag("shelf:title").assertDoesNotExist()
        rule.up()
        awaitTitle("Alpha")
    }

    @Test fun shelfOpenButtonOpensTheShownApp() {
        show("d1", "d2")
        rule.up()
        rule.assertFocused("shelf:open")
        rule.center()
        assertEquals(listOf("d1"), opened)
    }

    @Test fun noShelfWithoutADock() {
        show()
        rule.onNodeWithTag("shelf:title").assertDoesNotExist()
    }
}
