package tv.aura.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class MergeAppsTest {
    private fun app(pkg: String, label: String = pkg, activity: String = "Main", leanback: Boolean = false) =
        AppEntry(pkg, activity, label, leanback)

    @Test fun `leanback entry wins over launcher entry for same package`() {
        val result = mergeApps(
            leanback = listOf(app("a", activity = "Tv", leanback = true)),
            phone = listOf(app("a", activity = "Phone")),
            self = "me",
        )
        assertEquals(listOf("Tv"), result.map { it.activityName })
    }

    @Test fun `own package is excluded`() {
        val result = mergeApps(listOf(app("me", leanback = true), app("a", leanback = true)), listOf(app("me")), "me")
        assertEquals(listOf("a"), result.map { it.packageName })
    }

    @Test fun `result is sorted by label ignoring case`() {
        val result = mergeApps(listOf(app("1", "banana"), app("2", "Apple")), listOf(app("3", "cherry")), "me")
        assertEquals(listOf("Apple", "banana", "cherry"), result.map { it.label })
    }

    @Test fun `package with two activities yields one tile`() {
        val result = mergeApps(emptyList(), listOf(app("a", activity = "One"), app("a", activity = "Two")), "me")
        assertEquals(listOf("One"), result.map { it.activityName })
    }
}
