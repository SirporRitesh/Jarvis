package tv.aura.launcher

import android.os.SystemClock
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

/** To the first tile of the current row; rows do not let focus out sideways. */
fun ComposeTestRule.toRowStart() = repeat(7) { left() }

/** Hold OK long enough to count as a long press, then let go. */
fun ComposeTestRule.longPressCenter() {
    waitForIdle()
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val code = KeyEvent.KEYCODE_DPAD_CENTER
    val start = SystemClock.uptimeMillis()
    instrumentation.sendKeySync(KeyEvent(start, start, KeyEvent.ACTION_DOWN, code, 0))
    SystemClock.sleep(600)
    instrumentation.sendKeySync(KeyEvent(start, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1))
    waitForIdle()
    SystemClock.sleep(500) // the menu's window takes focus
    instrumentation.sendKeySync(KeyEvent(start, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
    waitForIdle()
}

/** Moves down the open menu to the named item and presses OK. */
fun ComposeTestRule.choose(tag: String) {
    repeat(10) {
        waitForIdle()
        if (runCatching { assertFocused("menu:$tag") }.isSuccess) return center()
        down()
    }
    throw AssertionError("menu item $tag was never focused")
}
