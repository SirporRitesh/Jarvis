package tv.aura.launcher.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.aura.launcher.apps.AppEntry

private const val TT = "io.gh.reisxd.tizentube.cobalt"
private const val YT = "com.google.android.youtube.tv"

internal fun app(pkg: String, label: String = pkg) = AppEntry(pkg, "Main", label, true)

class BuildLayoutTest {
    private fun HomeLayout.all() = dock + folders.flatMap { it.tiles } + library

    @Test fun `tizentube shows as Youtube with dot`() {
        val tile = buildLayout(listOf(app(TT, "TizenTube")), LauncherConfig()).all().single()
        assertEquals("Youtube", tile.label)
        assertEquals(Badge.DOT, tile.badge)
    }

    @Test fun `stock youtube hidden when tizentube installed`() {
        val layout = buildLayout(listOf(app(TT), app(YT, "YouTube")), LauncherConfig())
        assertEquals(listOf(TT), layout.all().map { it.app.packageName })
        assertEquals(listOf(YT), layout.hidden.map { it.app.packageName })
    }

    @Test fun `stock youtube visible when tizentube absent`() {
        val layout = buildLayout(listOf(app(YT, "YouTube")), LauncherConfig())
        assertEquals(listOf("YouTube"), layout.all().map { it.label })
        assertTrue(layout.hidden.isEmpty())
    }

    @Test fun `user unhide beats default`() {
        val config = LauncherConfig().setHidden(YT, false)
        val layout = buildLayout(listOf(app(TT), app(YT)), config)
        assertTrue(layout.hidden.isEmpty())
    }

    @Test fun `editing label keeps default badge`() {
        val tile = buildLayout(listOf(app(TT)), LauncherConfig().setLabel(TT, "Tube")).all().single()
        assertEquals("Tube", tile.label)
        assertEquals(Badge.DOT, tile.badge)
    }

    @Test fun `missing pinned package is skipped but stays in config`() {
        val config = LauncherConfig(pins = listOf("gone", "a"))
        assertEquals(listOf("a"), buildLayout(listOf(app("a")), config).dock.map { it.app.packageName })
        // reinstalled: back in its old place
        val again = buildLayout(listOf(app("a"), app("gone")), config)
        assertEquals(listOf("gone", "a"), again.dock.map { it.app.packageName })
    }

    @Test fun `pinned and foldered apps are not repeated in library`() {
        val config = LauncherConfig(pins = listOf("a"), folders = listOf(Folder("f", "Games", listOf("b"))))
        val layout = buildLayout(listOf(app("a"), app("b"), app("c")), config)
        assertEquals(listOf("c"), layout.library.map { it.app.packageName })
        assertEquals(listOf("b"), layout.folders.single().tiles.map { it.app.packageName })
    }

    @Test fun `empty folder is not shown`() {
        val config = LauncherConfig(folders = listOf(Folder("f", "Games", listOf("gone"))))
        assertTrue(buildLayout(listOf(app("a")), config).folders.isEmpty())
    }

    @Test fun `first run dock is the known streaming apps that are installed`() {
        val layout = buildLayout(listOf(app("in.startv.hotstar"), app("other"), app(TT)), LauncherConfig())
        assertEquals(listOf(TT, "in.startv.hotstar"), layout.dock.map { it.app.packageName })
        assertNull(LauncherConfig().pins)
    }
}
