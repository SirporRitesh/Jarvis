package tv.aura.launcher.config

import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigCodecTest {
    @Test fun `round trip preserves folders and overrides`() {
        val config = LauncherConfig(
            overrides = mapOf("a" to Override(customLabel = "A", badge = Badge.DOT, hidden = true)),
            pins = listOf("b"),
            folders = listOf(Folder("f", "Games", listOf("c"))),
            redirectHome = true,
        )
        assertEquals(config, decodeConfig(encodeConfig(config)))
    }

    @Test fun `null gives default`() = assertEquals(LauncherConfig(), decodeConfig(null))

    @Test fun `garbage text gives default`() = assertEquals(LauncherConfig(), decodeConfig("{not json"))

    @Test fun `unknown fields are ignored`() =
        assertEquals(listOf("a"), decodeConfig("""{"version":1,"pins":["a"],"future":true}""").pins)

    @Test fun `wrong field type gives default`() =
        assertEquals(LauncherConfig(), decodeConfig("""{"pins":"a"}"""))

    @Test fun `newer version gives default`() =
        assertEquals(LauncherConfig(), decodeConfig("""{"version":2,"pins":["a"]}"""))
}
