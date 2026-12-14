package tv.aura.launcher.apps

/** One tile per package; a TV (leanback) entry beats a phone entry. */
fun mergeApps(leanback: List<AppEntry>, phone: List<AppEntry>, self: String): List<AppEntry> =
    (leanback + phone)
        .filter { it.packageName != self }
        .distinctBy { it.packageName }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
