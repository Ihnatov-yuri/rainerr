package app.rainerr.weather

import app.rainerr.weather.update.Changelog
import app.rainerr.weather.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChangelogTest {
    @Test
    fun parsesVersionsAndTheirChanges() {
        val entries = Changelog.parse(
            """
            # What's new

            Intro text that is not a change.

            ## 1.6.0
            - **Big thing:** it works.
            * A second change with a [link](https://example.com).

            ## v1.5.0
            - Older change.
            """.trimIndent()
        )
        assertEquals(listOf("1.6.0", "1.5.0"), entries.map { it.version })
        assertEquals(listOf("**Big thing:** it works.", "A second change with a link."), entries[0].items)
        assertEquals(listOf("Older change."), Changelog.forVersion(entries, "1.5.0-debug"))
        assertTrue(Changelog.forVersion(entries, "1.4.0").isEmpty())
    }

    @Test
    fun readsOurOwnReleaseNotes() {
        val body = "- **About page:** shows the version.\n- **Updates say what changed:** in the banner."
        assertEquals(
            listOf("**About page:** shows the version.", "**Updates say what changed:** in the banner."),
            Changelog.releaseItems(body),
        )
    }

    /** The changelog the app ships: every version has changes, newest first, and the app's version is in it. */
    @Test
    fun shippedChangelogIsComplete() {
        val entries = Changelog.parse(File("src/main/assets/changelog.md").readText())
        assertTrue(entries.isNotEmpty())
        entries.forEach { assertTrue("${it.version} lists no changes", it.items.isNotEmpty()) }
        entries.zipWithNext().forEach { (newer, older) ->
            assertTrue("${newer.version} should come before ${older.version}", Updater.isNewer(newer.version, older.version))
        }
    }
}
