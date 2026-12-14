package tv.aura.launcher

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import tv.aura.launcher.config.LauncherConfig
import tv.aura.launcher.config.TIZENTUBE
import tv.aura.launcher.config.buildLayout
import tv.aura.launcher.ui.home.HomeScreen

class CleanHomeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(app(TIZENTUBE, "TizenTube"), app("d2", "Bravo"), app("d3", "Charlie"), app("lib1", "Delta"))

    private fun show() {
        rule.setContent {
            HomeScreen(
                buildLayout(apps, LauncherConfig(pins = listOf(TIZENTUBE, "d2", "d3"))),
                onOpen = {},
                onSettings = {},
            )
        }
    }

    private fun width(pkg: String): Dp = rule.onNodeWithTag("tile:$pkg").getUnclippedBoundsInRoot().width

    private fun assertWidth(expected: Float, actual: Dp) = assertEquals(expected, actual.value, 1f)

    @Test fun noNameIsPrintedUnderAnyTile() {
        show()
        rule.right()
        for (name in listOf("Bravo", "Charlie", "Delta")) rule.onNodeWithText(name).assertDoesNotExist()
    }

    @Test fun tizenTubeCardShowsTheSavedArtworkAndIsNamedYoutube() {
        show()
        rule.waitForIdle()
        rule.onNodeWithTag("tile:$TIZENTUBE").assertContentDescriptionEquals("Youtube")
        val pixels = rule.onNodeWithTag("tile:$TIZENTUBE").captureToImage().toPixelMap()
        var red = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
            val c = pixels[x, y]
            if (c.red > 0.85f && c.green < 0.15f && c.blue < 0.35f) red++
        }
        assertTrue("red pixels: $red", red > pixels.width * pixels.height / 50)
    }

    @Test fun onlyTheFocusedTileIsLarger() {
        show()
        rule.right()
        rule.waitForIdle()
        assertWidth(112f * 1.15f, width("d2"))
        assertWidth(112f, width("d3"))
        rule.right()
        rule.waitForIdle()
        assertWidth(112f, width("d2"))
        assertWidth(112f * 1.15f, width("d3"))
    }

    @Test fun focusGrowsGraduallyRatherThanJumping() {
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.mainClock.advanceTimeBy(96)
        val midway = width("d2").value
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("was $midway", midway > 113f && midway < 112f * 1.15f - 1f)
    }

    @Test fun theDockSitsLowAndOnlyAsWideAsItsTiles() {
        show()
        rule.waitForIdle()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag("dock:glass").getUnclippedBoundsInRoot()
        assertTrue("top ${dock.top}", dock.top > screen.bottom * 0.65f)
        // Three tiles, two gaps and the padding around them.
        assertTrue("width ${dock.width}", dock.width < 420.dp)
        assertEquals(screen.width.value / 2, (dock.left.value + dock.right.value) / 2, 2f)
    }

    @Test fun nothingOfTheLibraryPeeksUnderTheDock() {
        show()
        rule.waitForIdle()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val nodes = rule.onAllNodesWithTag("tile:lib1").fetchSemanticsNodes()
        val bottomPx = with(rule.density) { screen.bottom.toPx() }
        for (node in nodes) assertTrue("starts at ${node.positionInRoot.y}", node.positionInRoot.y >= bottomPx)
    }

    @Test fun aSingleRowOfOtherAppsIsCentredLikeTheDock() {
        show()
        rule.down()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        val tile = rule.onNodeWithTag("tile:lib1").getUnclippedBoundsInRoot()
        assertEquals(screen.width.value / 2, (tile.left.value + tile.right.value) / 2, 2f)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.getUnclippedBoundsInRoot() =
    fetchSemanticsNode().let { node ->
        val density = node.layoutInfo.density
        with(density) {
            val b = node.boundsInRoot
            androidx.compose.ui.unit.DpRect(b.left.toDp(), b.top.toDp(), b.right.toDp(), b.bottom.toDp())
        }
    }
