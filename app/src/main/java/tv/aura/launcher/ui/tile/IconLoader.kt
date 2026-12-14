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

/** 16:9 artwork for one card. */
class TileArt(val bitmap: ImageBitmap)

object IconLoader {
    private const val W = 258 // 112 dp at 320 dpi, plus the focus scale
    private const val H = 145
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
        val component = ComponentName(app.packageName, app.activityName)
        val info = pm.getActivityInfo(component, 0)
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // The TV banner is made for exactly this card: fill it, cropping what does not fit.
        val banner = pm.getActivityBanner(component) ?: pm.getApplicationBanner(app.packageName)
        if (banner != null && banner.intrinsicWidth > 0 && banner.intrinsicHeight > 0) {
            val scale = maxOf(W.toFloat() / banner.intrinsicWidth, H.toFloat() / banner.intrinsicHeight)
            banner.drawCentred(canvas, (banner.intrinsicWidth * scale).toInt(), (banner.intrinsicHeight * scale).toInt())
            return TileArt(bitmap.asImageBitmap())
        }

        val resources = pm.getResourcesForApplication(info.applicationInfo)
        val icon = info.iconResource.takeIf { it != 0 }?.let {
            runCatching { resources.getDrawableForDensity(it, DisplayMetrics.DENSITY_XXXHIGH, null) }.getOrNull()
        } ?: info.loadIcon(pm) ?: return null

        val background = (icon as? AdaptiveIconDrawable)?.background
        val foreground = (icon as? AdaptiveIconDrawable)?.foreground
        if (background != null && foreground != null) {
            // Its own background fills the card; the foreground sits in the middle of it.
            background.drawCentred(canvas, W, W)
            foreground.drawCentred(canvas, (H * 1.2f).toInt(), (H * 1.2f).toInt())
            return TileArt(bitmap.asImageBitmap())
        }

        // Legacy icon: centred on a plate tinted from its own colours.
        val scale = H * 0.68f / maxOf(icon.intrinsicWidth, icon.intrinsicHeight, 1)
        icon.drawCentred(canvas, (icon.intrinsicWidth * scale).toInt(), (icon.intrinsicHeight * scale).toInt())
        val plate = ColorUtils.blendARGB(android.graphics.Color.rgb(28, 30, 40), averageColor(bitmap).toArgbInt(), 0.3f)
        canvas.drawColor(plate, android.graphics.PorterDuff.Mode.DST_OVER)
        return TileArt(bitmap.asImageBitmap())
    }

    private fun Drawable.drawCentred(canvas: Canvas, width: Int, height: Int) {
        setBounds((W - width) / 2, (H - height) / 2, (W + width) / 2, (H + height) / 2)
        draw(canvas)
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
