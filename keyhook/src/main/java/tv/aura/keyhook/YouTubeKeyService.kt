package tv.aura.keyhook

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * The TCL remote's YouTube button sends KEYCODE_BUTTON_3 and the stock launcher opens the stock
 * YouTube app by package name. This service sees the key first, swallows it, and opens the
 * patched TizenTube build instead.
 *
 * A spare button, chosen at build time with -PjarvisKey=<code>, opens Jarvis over whatever is playing.
 * Every other key passes through untouched.
 */
class YouTubeKeyService : AccessibilityService() {

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val first = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        val jarvis = BuildConfig.JARVIS_KEY
        return when {
            event.keyCode == KEY_YOUTUBE -> { if (first) openTizenTube(); true }
            jarvis != 0 && event.keyCode == jarvis -> { if (first) openJarvis(); true }
            else -> {
                // Until a button is chosen, note the codes of non-typing keys so one can be picked.
                if (jarvis == 0 && first && !event.isPrintingKey) Log.i("keyhook", "key ${event.keyCode}")
                false
            }
        }
    }

    private fun openJarvis() {
        val intent = Intent().setClassName("tv.aura.bard", "tv.aura.bard.OverlayActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w("keyhook", "Jarvis is not installed")
        }
    }

    private fun openTizenTube() {
        val intent = packageManager.getLeanbackLaunchIntentForPackage(TIZENTUBE)
            ?: packageManager.getLaunchIntentForPackage(TIZENTUBE)
            ?: return // not installed: do nothing rather than fall back to the stock app
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private companion object {
        const val KEY_YOUTUBE = KeyEvent.KEYCODE_BUTTON_3
        const val TIZENTUBE = "io.gh.reisxd.tizentube.cobalt"
    }
}
