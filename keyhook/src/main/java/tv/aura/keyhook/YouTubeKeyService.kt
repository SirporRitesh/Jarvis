package tv.aura.keyhook

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * The TCL remote's YouTube button sends KEYCODE_BUTTON_3 and the stock launcher opens the stock
 * YouTube app by package name. This service sees the key first, swallows it, and opens the
 * patched TizenTube build instead. Every other key passes through untouched.
 */
class YouTubeKeyService : AccessibilityService() {

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KEY_YOUTUBE) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) openTizenTube()
        return true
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
