package app.mussi.fita.core

/** A game on several discs is one box. Its discs are told by their names: "Orbit (USA) (Disc 1).chd". */
object Discs {
    private val mark = Regex("""\s*[(\[]\s*(?:disc|disk|cd|dvd|gd)[\s_-]*(\d{1,2}|[a-d]|one|two|three|four)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val loose = Regex("""[\s_-]+(?:disc|disk|cd)[\s_-]*(\d{1,2})$""", RegexOption.IGNORE_CASE)
    private val words = listOf("one", "two", "three", "four")
    /** One disc can be a later print than its fellows. */
    private val print = Regex("""\s*[(\[](?:rev|v)\s*[\w.]+[)\]]""", RegexOption.IGNORE_CASE)

    private fun kind(file: String) = file.substringAfterLast('.', "").lowercase()
    private fun stem(file: String) = file.substringBeforeLast('.')
    private fun found(file: String) = stem(file).let { mark.find(it) ?: loose.find(it) }

    /** Which disc it is, or null for a game of one. */
    fun number(file: String): Int? = found(file)?.groupValues?.get(1)?.lowercase()?.let { d -> d.toIntOrNull() ?: words.indexOf(d).takeIf { it >= 0 }?.plus(1) ?: (d[0] - 'a' + 1) }
    /** The same for all discs of a game, and for a list of them. */
    fun key(file: String): String = stem(file).let { s -> found(file)?.let { s.removeRange(it.range) } ?: s }.replace(print, "").lowercase().trim()

    /** The boxes: for each the file that stands for it, and all its discs in their order, when it has more than one. */
    fun boxes(files: List<String>): List<Pair<Int, List<Int>>> {
        val lists = files.indices.filter { kind(files[it]) == "m3u" }
        val listKeys = lists.associateBy { key(files[it]) }
        val groups = LinkedHashMap<String, MutableList<Int>>()
        for (i in files.indices) if (i !in lists && number(files[i]) != null) groups.getOrPut(key(files[i]) + "." + kind(files[i])) { ArrayList() } += i
        // Two of one number aren't discs of one game: they stay as they are.
        val sets = groups.values.filter { g -> g.mapTo(HashSet()) { number(files[it]) }.size == g.size }
        val hidden = HashSet<Int>(); val all = HashMap<Int, List<Int>>()
        for (g in sets) {
            val discs = g.sortedBy { number(files[it]) }; val k = key(files[g[0]]); val title = Titles.of(files[g[0]])
            // A list of the discs stands for them. It can go without the country in its name.
            val list = listKeys[k] ?: lists.filter { Titles.of(files[it]) == title && Titles.bare(stem(files[it])) == stem(files[it]) }.singleOrNull()
            if (list != null) { hidden += discs; if (list !in all) all[list] = discs } else if (discs.size > 1) { hidden += discs.drop(1); all[discs[0]] = discs }
        }
        return files.indices.filter { it !in hidden }.map { it to all[it].orEmpty() }
    }
}
