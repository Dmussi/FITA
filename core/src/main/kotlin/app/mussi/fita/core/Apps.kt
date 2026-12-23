package app.mussi.fita.core

import java.net.URI

/** A page on the way to a download: which of its links leads on. */
class Step(val filter: String, val byText: Boolean, val byName: Boolean, val reverse: Boolean, val asIs: Boolean)

/** An app of a list in Obtainium's format, as far as FITA follows it. */
class StoreApp(
    val id: String, val name: String, val author: String, val url: String, val source: String,
    val kinds: List<String>, val about: String,
    val apkFilter: String = "", val apkFilterOut: Boolean = false, val apkIndex: Int = 0,
    val previews: Boolean = false, val titleFilter: String = "", val noDownload: Boolean = false, val otherId: Boolean = false,
    val versionPattern: String = "", val versionGroups: String = "", val versionFromPage: Boolean = false,
    val titleIsVersion: Boolean = false, val dateIsVersion: Boolean = false,
    val linkFilter: String = "", val anyLink: Boolean = false, val byName: Boolean = false, val reverse: Boolean = false, val asIs: Boolean = false,
    val steps: List<Step> = emptyList(), val headers: List<Pair<String, String>> = emptyList(),
) {
    val key get() = "$id|$url"
}

/** Choosing the right download. */
object Apps {
    private val chips = linkedMapOf(
        "arm64-v8a" to listOf("arm64", "aarch64", "v8a", "armv8"),
        "armeabi-v7a" to listOf("armeabi", "v7a", "armv7", "arm32"),
        "x86_64" to listOf("x86_64", "x86-64", "x64", "amd64"),
        "x86" to listOf("x86"),
    )
    private fun chip(name: String) = name.lowercase().let { n -> chips.entries.firstOrNull { (_, words) -> words.any { it in n } }?.key }

    /** Of a release's files (name to address), the one for a device that runs
     *  [abis]: its own kind first, else one that names no kind. */
    fun pick(files: List<Pair<String, String>>, app: StoreApp, abis: List<String>): String? {
        val wanted = app.apkFilter.takeIf { it.isNotBlank() }?.let(::Regex)
        val all = files.filter { it.first.endsWith(".apk", true) && (wanted == null || wanted.containsMatchIn(it.first) != app.apkFilterOut) }
        val mine = abis.firstNotNullOfOrNull { abi -> all.filter { chip(it.first) == abi }.ifEmpty { null } } ?: all.filter { chip(it.first) == null }
        return (mine.getOrNull(app.apkIndex) ?: mine.firstOrNull())?.second
    }

    /** What the app's own pattern finds in [text], with its "$1.$2" filled in. */
    fun version(app: StoreApp, text: String): String? {
        if (app.versionPattern.isBlank()) return null
        val m = Regex(app.versionPattern).find(text) ?: return null
        return Regex("""\$(\d+)""").replace(app.versionGroups.ifBlank { "$0" }) { m.groupValues.getOrNull(it.groupValues[1].toInt()).orEmpty() }.trim().ifEmpty { null }
    }

    private val anchor = Regex("""<a\s[^>]*?href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val bare = Regex("""https:(?:\\?/){2}[^\s"'<>\\]+(?:\\/[^\s"'<>\\]+)*""")

    /** A page's links with their words, https only. [any]: addresses outside of links too. */
    fun links(page: String, at: String, any: Boolean): List<Pair<String, String>> {
        val found = anchor.findAll(page).map { it.groupValues[1].replace("&amp;", "&") to it.groupValues[2].replace(Regex("<[^>]+>"), "").trim() }.toMutableList()
        if (any) bare.findAll(page).forEach { found += it.value.replace("\\/", "/") to "" }
        val base = URI(at)
        return found.mapNotNull { (to, words) -> runCatching { base.resolve(to.trim().replace(" ", "%20")).toString() to words }.getOrNull() }
            .filter { it.first.startsWith("https://") }.distinctBy { it.first }
    }

    /** The last one is the newest. */
    fun sorted(links: List<String>, byName: Boolean, reverse: Boolean, asIs: Boolean): List<String> {
        val inOrder = if (asIs) links else links.sortedWith { a, b -> natural(if (byName) last(a) else a, if (byName) last(b) else b) }
        return if (reverse) inOrder.reversed() else inOrder
    }
    private fun last(link: String) = link.trimEnd('/').substringAfterLast('/')

    private val runs = Regex("""\d+|\D+""")
    /** 9 comes before 10. */
    private fun natural(a: String, b: String): Int {
        val x = runs.findAll(a).map { it.value }.toList(); val y = runs.findAll(b).map { it.value }.toList()
        for ((p, q) in x zip y) {
            val c = if (p[0].isDigit() && q[0].isDigit()) p.toBigInteger().compareTo(q.toBigInteger()) else p.compareTo(q)
            if (c != 0) return c
        }
        return x.size - y.size
    }

    private val number = Regex("""\d+""")
    /** "v2.1" is newer than "2.0.3-abc". With nothing to compare it is not. */
    fun newer(offered: String, here: String): Boolean {
        val a = number.findAll(offered).map { it.value.toBigInteger() }.toList(); val b = number.findAll(here).map { it.value.toBigInteger() }.toList()
        if (a.isEmpty() || b.isEmpty()) return false
        for ((x, y) in a zip b) if (x != y) return x > y
        return a.size > b.size
    }
}
