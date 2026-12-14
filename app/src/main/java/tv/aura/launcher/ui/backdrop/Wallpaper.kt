package tv.aura.launcher.ui.backdrop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.pow
import kotlin.random.Random

/**
 * The one picture behind the launcher, painted here so no artwork ships in the app: a dusk sky,
 * a low sun and five ridges. [soft] is its blurred copy, made once; nothing is blurred live.
 */
object Wallpaper {
    private const val W = 960
    private const val H = 540

    val sharp: ImageBitmap by lazy { paint().asImageBitmap() }

    val soft: ImageBitmap by lazy {
        val small = Bitmap.createScaledBitmap(sharp.asAndroidBitmap(), W / 8, H / 8, true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val blurred = boxBlur(boxBlur(pixels, small.width, small.height, 3), small.width, small.height, 3)
        Bitmap.createBitmap(blurred, small.width, small.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    private fun paint(): Bitmap {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val random = Random(47)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

        brush.shader = LinearGradient(
            0f, 0f, 0f, H * 0.72f,
            intArrayOf(0xFF1D2148.toInt(), 0xFF4B4A80.toInt(), 0xFF9C7599.toInt(), 0xFFF0B29B.toInt()),
            floatArrayOf(0f, 0.4f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), brush)

        val sunX = W * 0.66f
        val sunY = H * 0.5f
        brush.shader = RadialGradient(
            sunX, sunY, 260f,
            intArrayOf(0x88FFE3C8.toInt(), 0x00FFD0B0),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), brush)
        brush.shader = null
        brush.color = 0xFFFFF1DC.toInt()
        canvas.drawCircle(sunX, sunY, 24f, brush)

        val ridges = intArrayOf(
            0xFF9A7397.toInt(), 0xFF735683.toInt(), 0xFF50406A.toInt(), 0xFF322A4C.toInt(), 0xFF1B1830.toInt(),
        )
        ridges.forEachIndexed { i, color ->
            brush.color = color
            canvas.drawPath(ridge(random, base = H * (0.6f + i * 0.095f), amplitude = 56f - i * 5), brush)
        }
        return bitmap
    }

    /** A skyline by repeated midpoint displacement. */
    private fun ridge(random: Random, base: Float, amplitude: Float): Path {
        var points = floatArrayOf(base - amplitude * random.nextFloat(), base - amplitude * random.nextFloat())
        repeat(7) { depth ->
            val roughness = amplitude / 1.85f.pow(depth)
            val next = FloatArray(points.size * 2 - 1)
            for (i in next.indices) {
                next[i] = if (i % 2 == 0) {
                    points[i / 2]
                } else {
                    (points[i / 2] + points[i / 2 + 1]) / 2 + (random.nextFloat() - 0.5f) * roughness
                }
            }
            points = next
        }
        return Path().apply {
            moveTo(0f, H.toFloat())
            points.forEachIndexed { i, y -> lineTo(W * i / (points.size - 1f), y) }
            lineTo(W.toFloat(), H.toFloat())
            close()
        }
    }
}
