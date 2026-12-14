package tv.aura.launcher

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.Folder
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen

class FolderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app("d1"), app("lib1"), app("lib2"), app("lib3"))
    private var config by mutableStateOf(LauncherConfig(pins = listOf("d1")))

    private val opened = mutableListOf<String>()

    private fun show(vararg inFolder: String) {
        if (inFolder.isNotEmpty()) config = config.copy(folders = listOf(Folder("g", "Games", inFolder.toList())))
        rule.setContent {
            HomeScreen(buildLayout(apps, config), onOpen = { opened += it.app.packageName }, onSettings = {}, onEdit = { config = it(config) })
        }
    }

    private fun openFolder() {
        rule.down()
        rule.toRowStart()
        rule.assertFocused("folder:g")
        rule.center()
    }

    @Test fun longPressOnFolderDoesNotOpenAnApp() {
        show("lib1", "lib2")
        rule.down()
        rule.toRowStart()
        rule.longPressCenter()
        assertEquals(emptyList<String>(), opened)
        rule.assertFocused("tile:lib1")
    }

    @Test fun folderOpensOverlayWithFirstTileFocused() {
        show("lib1", "lib2")
        openFolder()
        rule.assertFocused("tile:lib1")
    }

    @Test fun backClosesOverlayAndRefocusesFolder() {
        show("lib1", "lib2")
        openFolder()
        rule.back()
        rule.onNodeWithTag("tile:lib1").assertDoesNotExist()
        rule.assertFocused("folder:g")
    }

    @Test fun focusCannotLeaveOverlay() {
        show("lib1", "lib2")
        openFolder()
        repeat(2) { rule.up(); rule.left(); rule.down(); rule.right(); rule.right() }
        rule.assertFocused("tile:lib2")
    }

    @Test fun removingLastAppClosesOverlayAndRemovesFolder() {
        show("lib1")
        openFolder()
        rule.press(KeyEvent.KEYCODE_MENU)
        rule.choose("REMOVE_FROM_FOLDER")
        rule.onNodeWithTag("folder:g").assertDoesNotExist()
        assertEquals(emptyList<Folder>(), config.folders)
        rule.assertFocused("tile:lib1")
    }

    @Test fun removingOneOfTwoKeepsTheOverlayOnTheOther() {
        show("lib1", "lib2")
        openFolder()
        rule.press(KeyEvent.KEYCODE_MENU)
        rule.choose("REMOVE_FROM_FOLDER")
        rule.assertFocused("tile:lib2")
    }

    @Test fun puttingAnAppInANewFolderFocusesTheFolder() {
        show()
        rule.down()
        rule.toRowStart()
        rule.press(KeyEvent.KEYCODE_MENU)
        rule.choose("NEW_FOLDER")
        rule.down() // from the name to Save
        rule.center()
        assertEquals(listOf("lib1"), config.folders.single().packages)
        rule.assertFocused("folder:${config.folders.single().id}")
    }
}
