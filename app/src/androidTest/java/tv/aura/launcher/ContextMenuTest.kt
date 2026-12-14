package tv.aura.launcher

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen

class ContextMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app("d1"), app("d2"), app("d3"), app("lib1"), app("lib2"))
    private var config by mutableStateOf(LauncherConfig(pins = listOf("d1", "d2", "d3")))
    private val opened = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            HomeScreen(
                buildLayout(apps, config),
                onOpen = { opened += it.app.packageName },
                onSettings = {},
                onEdit = { config = it(config) },
            )
        }
    }

    private fun menu() = rule.press(KeyEvent.KEYCODE_MENU)

    @Test fun longPressOpensMenuAndReleaseDoesNotActivateAnItem() {
        show()
        rule.longPressCenter()
        rule.assertFocused("menu:UNPIN")
        assertEquals(listOf("d1", "d2", "d3"), config.pins)
        assertEquals(emptyList<String>(), opened)
    }

    @Test fun menuKeyOpensMenu() {
        show()
        menu()
        rule.assertFocused("menu:UNPIN")
    }

    @Test fun backClosesMenuAndRefocusesTile() {
        show()
        rule.right()
        menu()
        rule.back()
        rule.onNodeWithTag("menu:UNPIN").assertDoesNotExist()
        rule.assertFocused("tile:d2")
    }

    @Test fun hidingFocusedTileFocusesNeighbour() {
        show()
        rule.right()
        menu()
        rule.choose("HIDE")
        rule.onNodeWithTag("tile:d2").assertDoesNotExist()
        rule.assertFocused("tile:d3")
    }

    @Test fun hidingTheLastTileFocusesThePreviousOne() {
        show()
        rule.down()
        rule.toRowStart()
        rule.right()
        menu()
        rule.choose("HIDE")
        rule.assertFocused("tile:lib1")
    }

    @Test fun focusDoesNotJumpBackToAnOldTileAfterBack() {
        show()
        rule.right()
        menu()
        rule.choose("HIDE") // focus moves to d3
        rule.back() // back to the first tile
        rule.assertFocused("tile:d1")
        menu()
        rule.back()
        rule.assertFocused("tile:d1")
    }

    @Test fun movedTileKeepsFocus() {
        show()
        menu()
        rule.choose("MOVE_RIGHT")
        assertEquals(listOf("d2", "d1", "d3"), config.pins)
        rule.assertFocused("tile:d1")
    }

    @Test fun dpadLeavesTheNameFieldWithoutOpeningTheKeyboard() {
        show()
        menu()
        rule.choose("EDIT")
        rule.assertFocused("edit:name")
        rule.down()
        rule.assertFocused("edit:dot")
        rule.down()
        rule.assertFocused("edit:save")
    }

    @Test fun editingTheLabelSavesIt() {
        show()
        menu()
        rule.choose("EDIT")
        rule.center() // open the text box
        rule.onNodeWithTag("edit:field").performTextReplacement("Films")
        rule.onNodeWithTag("edit:field").performImeAction() // the keyboard's Done key
        rule.assertFocused("edit:save")
        rule.center()
        assertEquals("Films", config.overrides["d1"]?.customLabel)
        rule.assertFocused("tile:d1")
    }
}
