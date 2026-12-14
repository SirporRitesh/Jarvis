package tv.aura.launcher.config

/** Built-in overrides. They are applied at layout time and never saved, so they cannot overwrite edits. */
fun defaultOverride(packageName: String, installed: Set<String>): Override = when {
    packageName == TIZENTUBE -> Override(customLabel = "Youtube", badge = Badge.DOT)
    packageName == STOCK_YOUTUBE && TIZENTUBE in installed -> Override(hidden = true)
    else -> Override()
}

val FIRST_RUN_DOCK = listOf(
    TIZENTUBE,
    "com.graymatrix.did",
    "in.startv.hotstar",
    "com.netflix.ninja",
    "com.amazon.amazonvideo.livingroom",
)
