package app.mussi.fita.core

/** What FITA knows of ScreenScraper: its systems, its pictures' names, and which one to take. */
object ScreenScraper {
    val systems = mapOf("gb" to 9, "gbc" to 10, "gba" to 12, "nes" to 3, "snes" to 4, "n64" to 14, "nds" to 15, "3ds" to 17, "gc" to 13, "wii" to 16, "switch" to 225,
        "mastersystem" to 2, "megadrive" to 1, "gamegear" to 21, "dreamcast" to 23, "psx" to 57, "ps2" to 58, "psp" to 61, "pcengine" to 31, "atari2600" to 26,
        "lynx" to 28, "ngp" to 25, "wonderswan" to 45)

    /** FITA's pictures, which are ES-DE's folders too, and what ScreenScraper calls them, best first. */
    val kinds = linkedMapOf("covers" to listOf("box-2D"), "physicalmedia" to listOf("support-2D", "support-texture"), "spines" to listOf("box-2D-side"),
        "backcovers" to listOf("box-2D-back"), "screenshots" to listOf("ss"), "titlescreens" to listOf("sstitle"))

    class Media(val type: String, val region: String, val url: String)

    private val tag = Regex("""\(([^)]*)\)""")
    private val words = mapOf("usa" to "us", "us" to "us", "u" to "us", "america" to "us", "europe" to "eu", "e" to "eu", "eu" to "eu", "japan" to "jp", "j" to "jp", "world" to "wor", "w" to "wor",
        "brazil" to "br", "france" to "fr", "germany" to "de", "spain" to "sp", "italy" to "it", "korea" to "kr", "china" to "cn", "australia" to "au", "uk" to "uk", "canada" to "ca")

    /** The regions a file names, then the rest: a Japanese game keeps its Japanese box. */
    fun regions(file: String): List<String> =
        (tag.findAll(file).flatMap { it.groupValues[1].split(',') }.mapNotNull { words[it.trim().lowercase()] }.toList() + listOf("us", "wor", "eu", "ss", "uk", "jp")).distinct()

    fun pick(all: List<Media>, kind: String, regions: List<String>): Media? = of(all, kinds[kind].orEmpty(), regions)

    /** The booklet that came in the box, as a PDF. Big, so only asked for by name. */
    fun manual(all: List<Media>, regions: List<String>): Media? = of(all, listOf("manuel"), regions)

    private fun of(all: List<Media>, types: List<String>, regions: List<String>): Media? {
        for (type in types) {
            val some = all.filter { it.type == type && it.url.startsWith("http") }
            regions.firstNotNullOfOrNull { r -> some.firstOrNull { it.region == r } }?.let { return it }
            some.firstOrNull()?.let { return it }
        }
        return null
    }

    // ---- By name ---------------------------------------------------------------

    private fun words(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** What to look for first when a hack isn't known: the game it was made from, without its version. "Kazooie+NS" is a hack's mark, "Superstar Saga + Bowser's Minions" a title. */
    fun asked(title: String): String =
        title.replace(Regex("""(?<=\S)\+\S.*$"""), "").replace(Regex("""\s+(v|ver|version|rev)\.?\s*\d.*$""", RegexOption.IGNORE_CASE), "").trim().ifEmpty { title.trim() }

    /** It finds a name only as it is written there: "banjo kazooie" misses Banjo-Kazooie. So the long words are asked for too, one at a time. */
    fun tries(asked: String): List<String> = (listOf(asked.trim()) + words(asked).filter { it.length > 2 }.sortedByDescending { it.length }.take(3)).filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** How many of the words asked for are in one of a game's names. */
    fun fits(names: List<String>, asked: String): Int { val want = words(asked).distinct(); return names.maxOfOrNull { n -> val has = words(n); want.count { w -> has.any { it.startsWith(w) } } } ?: 0 }

    private val little = setOf("the", "a", "an", "of", "and", "s")
    private val roman = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10", "xi" to "11", "xii" to "12")
    private fun core(s: String) = words(s).map { roman[it] ?: it }.filter { it !in little }.sorted()

    /** The very same title, however it is written: "Legend of Zelda, The" is The Legend of Zelda, and VII is 7. One number more is another game. */
    fun same(names: List<String>, title: String): Boolean = core(title).let { t -> t.isNotEmpty() && names.any { core(it) == t } }

    fun full(asked: String) = words(asked).distinct().size

    /** The line under a game's name, as a gamelist gives it. */
    fun facts(year: String, maker: String, genre: String, players: String): String =
        listOf(year.take(4).filter { it.isDigit() }.takeIf { it.length == 4 }.orEmpty(), maker.trim(), genre.trim(),
            players.trim().let { if (it.isEmpty() || it == "0") "" else if (it == "1") "1 player" else "$it players" }).filter { it.isNotEmpty() }.joinToString("  ·  ")

    /** What a refusal means, in words. Null: only this game is unknown there. */
    fun refusal(code: Int, said: String): String? {
        val low = said.lowercase()
        return when {
            code == 404 || "non trouv" in low -> null
            "veloppeur" in low || "developer" in low -> "ScreenScraper doesn't know this FITA. Its key may have changed."
            code == 403 || code == 401 && "login" in low || "identifiants" in low -> "ScreenScraper doesn't know this username and password."
            code == 430 || code == 431 || "quota" in low -> "That's all ScreenScraper gives your account today. Go on tomorrow, FITA keeps what it has."
            code == 429 -> "ScreenScraper is busy with your account elsewhere. Try again in a minute."
            code == 423 || code == 401 || code in 500..599 -> "ScreenScraper is closed or too busy right now. Try again later."
            else -> "ScreenScraper answered $code."
        }
    }
}
