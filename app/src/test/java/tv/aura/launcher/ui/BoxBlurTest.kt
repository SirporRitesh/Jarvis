package tv.aura.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.aura.launcher.ui.backdrop.boxBlur

class BoxBlurTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val teal = 0xFF2F7D8C.toInt()

    @Test fun aFlatColourStaysTheSame() {
        val out = boxBlur(IntArray(36) { teal }, width = 6, height = 6, radius = 2)
        assertTrue(out.all { it == teal })
    }

    @Test fun aHardEdgeBecomesASoftOne() {
        // Left half black, right half white.
        val out = boxBlur(IntArray(32) { if (it % 8 < 4) black else white }, width = 8, height = 4, radius = 2)
        val row = (0 until 8).map { out[it] and 0xFF }
        assertTrue("$row", row.zipWithNext().all { (a, b) -> a <= b })
        assertTrue("$row", row[3] in 60..200 && row[4] in 60..200)
        assertEquals(0xFF, out[0] ushr 24)
    }
}
