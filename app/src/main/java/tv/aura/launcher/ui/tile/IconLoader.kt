package tv.aura.launcher.ui.tile

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.aura.launcher.apps.AppEntry

/** Square artwork for one tile, ready to be clipped to the tile shape. */
class TileArt(val bitmap: ImageBitmap, val tint: Color)

object IconLoader {
    private const val PX = 228 // 104 dp at 320 dpi, plus the focus scale
    private val cache = object : LruCache<String, TileArt>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: TileArt) = value.bitmap.width * value.bitmap.height * 4
    }

    /** null when the package cannot be read; the tile then shows its initial. */
    suspend fun load(context: Context, app: AppEntry): TileArt? = withContext(Dispatchers.IO) {
        runCatching {
            val pm = context.packageManager
            val key = "${app.packageName}/${app.activityName}@${pm.getPackageInfo(app.packageName, 0).lastUpdateTime}"
            cache[key] ?: render(context, app)?.also { cache.put(key, it) }
        }.getOrNull()
    }

    private fun render(context: Context, app: AppEntry): TileArt? {
        val pm = context.packageManager
        val info = pm.getActivityInfo(ComponentName(app.packageName, app.activityName), 0)
        val resources = pm.getResourcesForApplication(info.applicationInfo)
        val icon: Drawable? = info.iconResource.takeIf { it != 0 }?.let {
            runCatching { resources.getDrawableForDensity(it, DisplayMetrics.DENSITY_XXXHIGH, null) }.getOrNull()
        }
        val drawable = icon ?: pm.getActivityBanner(ComponentName(app.packageName, app.activityName))
            ?: info.loadIcon(pm) ?: return null

        val bitmap = Bitmap.createBitmap(PX, PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (drawable is AdaptiveIconDrawable) {
            // Layers are 108 units wide with 72 visible, so draw them a quarter oversize on each side.
            val bleed = PX / 4
            listOfNotNull(drawable.background, drawable.foreground).forEach {
                it.setBounds(-bleed, -bleed, PX + bleed, PX + bleed)
                it.draw(canvas)
            }
            return TileArt(bitmap.asImageBitmap(), averageColor(bitmap))
        }

        // Legacy icon or wide banner: centred on a plate tinted from its own colours.
        val w = drawable.intrinsicWidth.coerceAtLeast(1)
        val h = drawable.intrinsicHeight.coerceAtLeast(1)
        val box = if (w > h * 1.3f) PX * 0.86f else PX * 0.6f
        val scale = box / maxOf(w, h)
        val dw = (w * scale).toInt()
        val dh = (h * scale).toInt()
        drawable.setBounds((PX - dw) / 2, (PX - dh) / 2, (PX + dw) / 2, (PX + dh) / 2)
        drawable.draw(canvas)
        val tint = averageColor(bitmap)
        val plate = ColorUtils.blendARGB(android.graphics.Color.rgb(28, 30, 40), tint.toArgbInt(), 0.3f)
        canvas.drawColor(plate, android.graphics.PorterDuff.Mode.DST_OVER)
        return TileArt(bitmap.asImageBitmap(), tint)
    }

    private fun Color.toArgbInt() =
        android.graphics.Color.rgb((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

    private fun averageColor(bitmap: Bitmap): Color {
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0L
        for (x in 0 until bitmap.width step 8) for (y in 0 until bitmap.height step 8) {
            val c = bitmap.getPixel(x, y)
            if (android.graphics.Color.alpha(c) < 200) continue
            r += android.graphics.Color.red(c)
            g += android.graphics.Color.green(c)
            b += android.graphics.Color.blue(c)
            n++
        }
        return if (n == 0L) Color(0xFF8F86F0) else Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }
}
