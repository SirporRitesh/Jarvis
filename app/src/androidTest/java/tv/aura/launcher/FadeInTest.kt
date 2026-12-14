package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.ui.FadeIn

class FadeInTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun brightness() = rule.onNodeWithTag("frame").captureToImage().toPixelMap()[10, 10].red

    @Test fun aScreenArrivesGraduallyAndEndsFullyVisible() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.testTag("frame").size(40.dp).background(Color.Black)) {
                FadeIn { Box(Modifier.size(40.dp).background(Color.White)) }
            }
        }
        rule.mainClock.advanceTimeBy(128)
        val midway = brightness()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("midway $midway", midway > 0.05f && midway < 0.95f)
        assertTrue(brightness() > 0.99f)
    }
}
