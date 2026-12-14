package tv.aura.launcher.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConfigOpsTest {
    @Test fun `eighth pin returns null`() {
        val seven = (1..7).map { "p$it" }
        assertNull(LauncherConfig().pin("p8", seven))
    }

    @Test fun `pins of uninstalled apps do not count against the limit`() {
        val config = LauncherConfig(pins = (1..7).map { "p$it" })
        val result = config.pin("new", currentDock = listOf("p1"))!!
        assertEquals((1..7).map { "p$it" } + "new", result.pins)
    }

    @Test fun `pin on first run keeps the seeded dock`() {
        assertEquals(listOf("a", "b"), LauncherConfig().pin("b", listOf("a"))!!.pins)
    }

    @Test fun `pinning removes the app from its folder`() {
        val config = LauncherConfig(folders = listOf(Folder("f", "F", listOf("a", "b"))))
        assertEquals(listOf("b"), config.pin("a", emptyList())!!.folders.single().packages)
    }

    @Test fun `unpin removes from dock`() {
        assertEquals(listOf("a"), LauncherConfig().unpin("b", listOf("a", "b")).pins)
    }

    @Test fun `move swaps with the visible neighbour`() {
        val config = LauncherConfig(pins = listOf("a", "gone", "b"))
        assertEquals(listOf("b", "gone", "a"), config.move("a", 1, listOf("a", "b")).pins)
    }

    @Test fun `move clamps at both ends`() {
        val config = LauncherConfig(pins = listOf("a", "b"))
        assertEquals(config.pins, config.move("a", -1, listOf("a", "b")).pins)
        assertEquals(config.pins, config.move("b", 1, listOf("a", "b")).pins)
    }

    @Test fun `new folder takes the app out of the dock`() {
        val result = LauncherConfig().createFolder("a", "Games", listOf("a", "b"))
        assertEquals(listOf("b"), result.pins)
        assertEquals("Games", result.folders.single().name)
        assertEquals(listOf("a"), result.folders.single().packages)
    }

    @Test fun `adding to a folder moves the app between folders and drops emptied ones`() {
        val config = LauncherConfig(folders = listOf(Folder("x", "X", listOf("a")), Folder("y", "Y", listOf("b"))))
        val result = config.addToFolder("a", "y", emptyList())
        assertEquals(listOf(Folder("y", "Y", listOf("b", "a"))), result.folders)
    }

    @Test fun `removing the last app removes the folder`() {
        val config = LauncherConfig(folders = listOf(Folder("x", "X", listOf("a"))))
        assertEquals(emptyList<Folder>(), config.removeFromFolder("a").folders)
    }
}
