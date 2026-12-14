package tv.aura.launcher.ui.tile

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Rounded square whose curvature eases into the straight edges (superellipse corners). */
object Squircle : Shape {
    private const val STEPS = 16
    private const val EXPONENT = 4.0

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        // The curve starts earlier than a circular corner of the same visual radius.
        val extent = min(with(density) { 24.dp.toPx() } * 1.5f, min(size.width, size.height) / 2f)
        val path = Path()
        var first = true
        // Corner centres in drawing order, each with the angle its quarter starts at.
        val corners = listOf(
            Triple(size.width - extent, extent, 1.5 * PI),
            Triple(size.width - extent, size.height - extent, 0.0),
            Triple(extent, size.height - extent, 0.5 * PI),
            Triple(extent, extent, PI),
        )
        for ((cx, cy, start) in corners) {
            for (i in 0..STEPS) {
                val angle = start + (PI / 2) * i / STEPS
                val c = cos(angle)
                val s = sin(angle)
                val x = cx + extent * (Math.signum(c) * kotlin.math.abs(c).pow(2 / EXPONENT)).toFloat()
                val y = cy + extent * (Math.signum(s) * kotlin.math.abs(s).pow(2 / EXPONENT)).toFloat()
                if (first) path.moveTo(x, y) else path.lineTo(x, y)
                first = false
            }
        }
        path.close()
        return Outline.Generic(path)
    }
}
