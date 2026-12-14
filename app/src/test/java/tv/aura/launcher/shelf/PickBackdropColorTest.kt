package tv.aura.launcher.shelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickBackdropColorTest {
    private val navy = 0xFF101830.toInt()
    private val plum = 0xFF301830.toInt()
    private val moss = 0xFF183018.toInt()

    private fun lightness(c: Int): Float {
        val parts = listOf(c shr 16, c shr 8, c).map { (it and 0xFF) / 255f }
        return (parts.max() + parts.min()) / 2
    }

    @Test fun `dark muted first, then muted, then dominant`() {
        assertEquals(navy, pickBackdropColor(navy, plum, moss))
        assertEquals(plum, pickBackdropColor(null, plum, moss))
        assertEquals(moss, pickBackdropColor(null, null, moss))
    }

    @Test fun `bright colour is darkened to the lightness cap, keeping its hue`() {
        val result = pickBackdropColor(0xFF66CCFF.toInt(), null, null)
        assertEquals(0.28f, lightness(result), 0.01f)
        val r = (result shr 16) and 0xFF
        val g = (result shr 8) and 0xFF
        val b = result and 0xFF
        assertTrue(b > g && g > r)
    }

    @Test fun `white becomes a dark grey`() =
        assertEquals(0.28f, lightness(pickBackdropColor(-1, null, null)), 0.01f)

    @Test fun `fallback when there is no colour`() =
        assertEquals(0xFF1A1D26.toInt(), pickBackdropColor(null, null, null))
}
