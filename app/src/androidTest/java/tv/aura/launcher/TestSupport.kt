package tv.aura.launcher

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import tv.aura.launcher.apps.AppEntry

fun app(pkg: String, label: String = pkg) = AppEntry(pkg, "Main", label, true)

/** Real key events through the window, as a remote would send them. */
fun ComposeTestRule.press(keyCode: Int) {
    waitForIdle()
    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    waitForIdle()
}

fun ComposeTestRule.up() = press(KeyEvent.KEYCODE_DPAD_UP)
fun ComposeTestRule.down() = press(KeyEvent.KEYCODE_DPAD_DOWN)
fun ComposeTestRule.left() = press(KeyEvent.KEYCODE_DPAD_LEFT)
fun ComposeTestRule.right() = press(KeyEvent.KEYCODE_DPAD_RIGHT)
fun ComposeTestRule.center() = press(KeyEvent.KEYCODE_DPAD_CENTER)
fun ComposeTestRule.back() = press(KeyEvent.KEYCODE_BACK)

fun ComposeTestRule.assertFocused(tag: String) {
    waitForIdle()
    onNodeWithTag(tag).assertIsFocused()
}
