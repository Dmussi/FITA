package app.mussi.fita.core

/** A Switch game is often several files: itself, its updates and add-ons, and what Peanuts Native built of it. */
object SwitchFiles {
    private val dumps = setOf("nsp", "nsz", "xci", "xcz")
    private val id = Regex("""(?<![0-9a-f])(0[0-9a-f]{15})(?![0-9a-f])""", RegexOption.IGNORE_CASE)
    private val more = Regex("""[(\[]\s*(upd|update|dlc|patch|add-?on)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val words = Regex("""\b(update|upd|dlc|patch|base|v?\d+(\.\d+)+|v\d+)\b""", RegexOption.IGNORE_CASE)
    private val version = Regex("""\[v(\d+)]""", RegexOption.IGNORE_CASE)
    /** Nintendo numbers its updates in steps of 65536, so these are known without their brackets. */
    private val step = Regex("""(?<![a-z0-9])v(\d{5,})(?!\d)""", RegexOption.IGNORE_CASE)

    private fun kind(file: String) = file.substringAfterLast('.', "").lowercase()

    /** Made by Peanuts Native, and played only there: a built game, or the pointer to one it keeps for frontends. */
    fun native(file: String) = kind(file) == "nup" || kind(file) == "nutshell"

    /** What Peanuts Native keeps beside a game while it builds it: no games in there. */
    fun parts(parent: String, folder: String): Boolean = folder.lowercase().let {
        (it.endsWith("-work") && id.matches(it.removeSuffix("-work"))) || ((it == "pack" || it == "peanuts") && id.matches(parent)) }

    /** The same for all files of one game, however each is called. [stem] is a file's name without its extension. */
    fun key(stem: String): String = Titles.bare(stem).replace(words, " ").lowercase().filter(Char::isLetterOrDigit)

    /** The game's own number: an update's and an add-on's lead to it. */
    private fun number(file: String): Long? = id.find(file)?.groupValues?.get(1)?.toLong(16)?.and(0x1FFFL.inv())

    /** An update or an add-on, by its name. */
    fun extra(file: String): Boolean {
        if (kind(file) !in dumps) return false
        if (more.containsMatchIn(file)) return true
        id.find(file)?.let { return !it.value.endsWith("000") }
        return kind(file).startsWith("ns") && ((version.find(file)?.groupValues?.get(1)?.toLongOrNull() ?: 0) > 0 ||
            step.findAll(file).any { (it.groupValues[1].toLongOrNull() ?: 1) % 65536 == 0L })
    }

    /** Which of the files, given with their sizes, are boxes on the shelf: one for the game, and one for its native build. */
    fun boxes(files: List<Pair<String, Long>>): Set<Int> {
        class Group(val native: Boolean) { val all = ArrayList<Int>(); val numbers = HashSet<Long>(); val keys = HashSet<String>() }
        val kept = HashSet<Int>(); val groups = ArrayList<Group>()
        for ((i, f) in files.withIndex()) {
            val native = native(f.first)
            if (!native && kind(f.first) !in dumps) { kept += i; continue }
            val n = number(f.first); val stem = f.first.substringBeforeLast('.'); val k = if (id.matches(stem)) "" else key(stem)
            val g = groups.firstOrNull { it.native == native && ((n != null && n in it.numbers) || (k.isNotEmpty() && k in it.keys)) } ?: Group(native).also { groups += it }
            g.all += i; if (n != null) g.numbers += n; if (k.isNotEmpty()) g.keys += k
        }
        for (g in groups) {
            // Of a native game, one that has its name; the game itself before the pointer to it.
            if (g.native) { kept += g.all.minBy { i -> val f = files[i].first; (if (id.matches(f.substringBeforeLast('.'))) 2 else 0) + (if (kind(f) == "nup") 0 else 1) }; continue }
            val whole = g.all.filter { !extra(files[it].first) }
            // Names that call all of them updates: the biggest is the game, unless its native build is here.
            val built = groups.any { it.native && (it.numbers.any(g.numbers::contains) || it.keys.any(g.keys::contains)) }
            whole.ifEmpty { if (g.all.size > 1 && !built) g.all else emptyList() }.maxByOrNull { files[it].second }?.let { kept += it }
        }
        return kept
    }
}
