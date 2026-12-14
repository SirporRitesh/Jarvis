package tv.aura.launcher.shelf

import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_LIGHTNESS = 0.28f
private const val FALLBACK = 0xFF1A1D26.toInt()

/** A backdrop colour from an icon's swatches, never light enough to fight the text. */
fun pickBackdropColor(darkMuted: Int?, muted: Int?, dominant: Int?): Int {
    val color = darkMuted ?: muted ?: dominant ?: return FALLBACK
    val r = ((color shr 16) and 0xFF) / 255f
    val g = ((color shr 8) and 0xFF) / 255f
    val b = (color and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val lightness = (max + min) / 2
    if (lightness <= MAX_LIGHTNESS) return color

    // Same hue and saturation in HSL, at the capped lightness.
    val chroma = max - min
    val saturation = if (chroma == 0f) 0f else chroma / (1 - abs(2 * lightness - 1))
    val newChroma = (1 - abs(2 * MAX_LIGHTNESS - 1)) * saturation.coerceAtMost(1f)
    fun channel(value: Float): Int {
        val position = if (chroma == 0f) 0.5f else (value - min) / chroma
        return ((MAX_LIGHTNESS - newChroma / 2 + position * newChroma) * 255).roundToInt().coerceIn(0, 255)
    }
    return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}
