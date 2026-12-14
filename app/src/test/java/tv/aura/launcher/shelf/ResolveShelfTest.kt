package tv.aura.launcher.shelf

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.aura.launcher.config.Badge
import tv.aura.launcher.config.Tile
import tv.aura.launcher.config.app

class ResolveShelfTest {
    private val tile = Tile(app("a"), "A", Badge.NONE)
    private val card = SpotlightCard("a", "Headline", "Body", 0)
    private fun session(pkg: String, title: String = "Song") = MediaSnapshot(pkg, title, null, true, null)

    @Test fun `live session for focused package wins`() {
        val s = session("a")
        assertEquals(ShelfContent.Media(tile, s), resolveShelf(tile, listOf(s), mapOf("a" to card)))
    }

    @Test fun `session of another app is ignored`() =
        assertEquals(ShelfContent.Hero(tile), resolveShelf(tile, listOf(session("b")), emptyMap()))

    @Test fun `blank title session is ignored`() =
        assertEquals(ShelfContent.Hero(tile), resolveShelf(tile, listOf(session("a", "  ")), emptyMap()))

    @Test fun `card used when no session`() =
        assertEquals(ShelfContent.Spotlight(tile, card), resolveShelf(tile, emptyList(), mapOf("a" to card)))

    @Test fun `hero otherwise`() =
        assertEquals(ShelfContent.Hero(tile), resolveShelf(tile, emptyList(), emptyMap()))
}
