package tv.aura.launcher.ui.backdrop

/** Opaque ARGB pixels blurred with a box filter, across then down. */
fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
    fun pass(from: IntArray, stepX: Int, stepY: Int) = IntArray(from.size) { i ->
        val x = i % width
        val y = i / width
        var r = 0
        var g = 0
        var b = 0
        for (k in -radius..radius) {
            val p = from[(y + k * stepY).coerceIn(0, height - 1) * width + (x + k * stepX).coerceIn(0, width - 1)]
            r += p shr 16 and 0xFF
            g += p shr 8 and 0xFF
            b += p and 0xFF
        }
        val n = radius * 2 + 1
        (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
    }
    return pass(pass(pixels, 1, 0), 0, 1)
}
