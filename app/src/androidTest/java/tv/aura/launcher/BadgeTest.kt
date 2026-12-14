package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.Badge
import tv.aura.launcher.config.Tile
import tv.aura.launcher.ui.Accent
import tv.aura.launcher.ui.tile.AppTile

class BadgeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun cornerDotStaysVisibleWhenTheTileIsFocused() {
        val focus = FocusRequester()
        rule.setContent {
            Box(Modifier.testTag("frame").padding(20.dp)) {
                AppTile(
                    Tile(app("none"), "Youtube", Badge.DOT),
                    onClick = {}, onLongClick = {}, onFocused = {},
                    modifier = Modifier.focusRequester(focus),
                )
            }
        }
        rule.runOnIdle { focus.requestFocus() }
        rule.waitForIdle()
        val pixels = rule.onNodeWithTag("frame").captureToImage().toPixelMap()
        // Look for the accent colour in the tile's top-right quarter.
        val found = (pixels.width / 2 until pixels.width).any { x ->
            (0 until pixels.height / 3).any { y ->
                val c = pixels[x, y]
                kotlin.math.abs(c.red - Accent.red) < 0.04f &&
                    kotlin.math.abs(c.green - Accent.green) < 0.04f &&
                    kotlin.math.abs(c.blue - Accent.blue) < 0.04f
            }
        }
        assertTrue("corner dot not drawn over the focused tile", found)
    }
}
