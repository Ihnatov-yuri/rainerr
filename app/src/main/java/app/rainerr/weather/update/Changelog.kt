package app.rainerr.weather.update

import android.content.Context

/**
 * What changed in each version, for people rather than developers. The source is `assets/changelog.md`:
 * a `## <version>` heading per release, newest first, and one `- ` line per change. The release workflow
 * publishes a version's lines as its GitHub release notes, so an available update carries the same text.
 */
object Changelog {
    data class Entry(val version: String, val items: List<String>)

    fun load(context: Context): List<Entry> =
        runCatching { context.assets.open("changelog.md").bufferedReader().use { parse(it.readText()) } }
            .getOrDefault(emptyList())

    /** The changes of [version] ("1.0.0", also "1.0.0-debug"), or none when the changelog has no entry. */
    fun forVersion(entries: List<Entry>, version: String): List<String> =
        entries.firstOrNull { it.version == version.substringBefore('-') }?.items.orEmpty()

    internal fun parse(markdown: String): List<Entry> {
        val entries = mutableListOf<Entry>()
        var version: String? = null
        var items = mutableListOf<String>()
        fun flush() {
            version?.let { if (items.isNotEmpty()) entries += Entry(it, items) }
        }
        for (raw in markdown.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("## ") -> {
                    flush()
                    version = line.removePrefix("## ").trim().removePrefix("v")
                    items = mutableListOf()
                }
                version != null -> bullet(line)?.let { items += it }
            }
        }
        flush()
        return entries
    }

    /** The changes listed in a GitHub release body, which holds a version's changelog lines as they are. */
    fun releaseItems(body: String): List<String> = body.lineSequence().mapNotNull { bullet(it.trim()) }.toList()

    private fun bullet(line: String): String? {
        if (!line.startsWith("- ") && !line.startsWith("* ")) return null
        return line.drop(2).trim().replace(LINK) { it.groupValues[1] }.takeIf { it.isNotEmpty() }
    }

    private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
}
