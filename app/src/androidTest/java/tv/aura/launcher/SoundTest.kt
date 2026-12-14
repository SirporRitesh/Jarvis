package tv.aura.launcher

import android.view.KeyEvent
import android.view.SoundEffectConstants
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen
import tv.aura.launcher.ui.sound.LocalUiSound
import tv.aura.launcher.ui.sound.UiSound

class SoundTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app("d1"), app("d2"), app("lib1"))
    private val played = mutableListOf<Int>()

    private fun show() {
        rule.setContent {
            CompositionLocalProvider(LocalUiSound provides UiSound { played += it }) {
                HomeScreen(
                    buildLayout(apps, LauncherConfig(pins = listOf("d1", "d2"))),
                    onOpen = {},
                    onSettings = {},
                )
            }
        }
        rule.assertFocused("tile:d1")
    }

    @Test fun eachMoveOfFocusPlaysOneSoundForItsDirection() {
        show()
        rule.right()
        rule.left()
        rule.down()
        rule.up()
        assertEquals(
            listOf(
                SoundEffectConstants.NAVIGATION_RIGHT,
                SoundEffectConstants.NAVIGATION_LEFT,
                SoundEffectConstants.NAVIGATION_DOWN,
                SoundEffectConstants.NAVIGATION_UP,
            ),
            played,
        )
    }

    @Test fun pushingAgainstTheEdgeIsSilent() {
        show()
        rule.left()
        rule.right()
        rule.right()
        assertEquals(listOf(SoundEffectConstants.NAVIGATION_RIGHT), played)
    }

    @Test fun okPlaysOneClick() {
        show()
        rule.center()
        assertEquals(listOf(SoundEffectConstants.CLICK), played)
    }

    @Test fun aLongPressPlaysNoClick() {
        show()
        rule.longPressCenter()
        assertEquals(emptyList<Int>(), played)
    }

    @Test fun theMenuHasTheSameSounds() {
        show()
        rule.press(KeyEvent.KEYCODE_MENU)
        rule.down()
        rule.center()
        assertEquals(listOf(SoundEffectConstants.NAVIGATION_DOWN, SoundEffectConstants.CLICK), played)
    }
}
