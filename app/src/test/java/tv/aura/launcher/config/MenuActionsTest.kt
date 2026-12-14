package tv.aura.launcher.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.aura.launcher.config.MenuAction.ADD_TO_FOLDER
import tv.aura.launcher.config.MenuAction.APP_INFO
import tv.aura.launcher.config.MenuAction.EDIT
import tv.aura.launcher.config.MenuAction.HIDE
import tv.aura.launcher.config.MenuAction.MOVE_LEFT
import tv.aura.launcher.config.MenuAction.MOVE_RIGHT
import tv.aura.launcher.config.MenuAction.NEW_FOLDER
import tv.aura.launcher.config.MenuAction.PIN
import tv.aura.launcher.config.MenuAction.REMOVE_FROM_FOLDER
import tv.aura.launcher.config.MenuAction.UNPIN

class MenuActionsTest {
    private val apps = (1..9).map { app("p$it") }
    private fun layout(vararg pins: String, folders: List<Folder> = emptyList()) =
        buildLayout(apps, LauncherConfig(pins = pins.toList(), folders = folders))

    private fun HomeLayout.tile(pkg: String) =
        (dock + folders.flatMap { it.tiles } + library).first { it.app.packageName == pkg }

    @Test fun `docked tile offers unpin and moves but not pin`() {
        val l = layout("p1", "p2", "p3")
        assertEquals(listOf(UNPIN, MOVE_LEFT, MOVE_RIGHT, NEW_FOLDER, EDIT, HIDE, APP_INFO), menuActions(l.tile("p2"), l))
    }

    @Test fun `end tiles omit the impossible move`() {
        val l = layout("p1", "p2")
        assertFalse(MOVE_LEFT in menuActions(l.tile("p1"), l))
        assertFalse(MOVE_RIGHT in menuActions(l.tile("p2"), l))
    }

    @Test fun `library tile can be pinned until the dock is full`() {
        val open = layout("p1")
        assertTrue(PIN in menuActions(open.tile("p9"), open))
        val full = layout("p1", "p2", "p3", "p4", "p5", "p6", "p7")
        assertFalse(PIN in menuActions(full.tile("p9"), full))
    }

    @Test fun `folder actions depend on which folders exist`() {
        val l = layout("p1", folders = listOf(Folder("x", "X", listOf("p2"))))
        assertTrue(ADD_TO_FOLDER in menuActions(l.tile("p9"), l))
        assertTrue(REMOVE_FROM_FOLDER in menuActions(l.tile("p2"), l))
        assertFalse(ADD_TO_FOLDER in menuActions(l.tile("p2"), l))
    }
}
