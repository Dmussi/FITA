package app.mussi.fita.core

/** The same game goes by slightly different names in every list. */
object Names {
    private val marks = Regex("~[^~]*~"); private val tags = Regex("""\([^)]*\)|\[[^\]]*]"""); private val other = Regex("[^a-z0-9]+")
    private val article = Regex("^(.*?), (the|a|an|le|la|les|el|los|der|die|das)\\b(.*)$")

    /** Letters and digits only: no region, no accents, "Orbit, The" as "The Orbit". */
    fun plain(title: String): String {
        var t = Titles.fold(title.replace(marks, " ").replace(tags, " ")).replace("&", " and ").replace(" _ ", " and ").trim()
        article.find(t)?.let { t = "${it.groupValues[2]} ${it.groupValues[1]}${it.groupValues[3]}" }
        return t.replace(other, "")
    }

    /** The one [title] names: the same name, or else the only one that starts
     *  like it. A set's title can hold several: "A | B". */
    fun <T> pick(all: List<T>, title: String, of: (T) -> String): T? {
        val want = plain(title); if (want.length < 3) return null
        val named = all.map { g -> g to of(g).split('|').map(::plain).filter { it.isNotEmpty() } }
        named.firstOrNull { want in it.second }?.let { return it.first }
        if (want.length < 6) return null
        return named.filter { (_, n) -> n.any { it.startsWith(want) || it.length >= 6 && want.startsWith(it) } }.singleOrNull()?.first
    }

    /** A system's covers by name, as the libretro project files them. */
    class Covers(files: List<String>) {
        private val exact = files.associateBy { it.removeSuffix(".png").lowercase() }
        private val byTitle = files.groupBy { plain(it.removeSuffix(".png")) }
        private val regions = listOf("usa", "world", "europe", "japan")
        private val odd = Regex("""\((demo|beta|proto|sample|kiosk|pirate|hack|unl|program|aftermarket|virtual console|rev|test)""", RegexOption.IGNORE_CASE)

        /** The file for a game called [file], or null. */
        fun of(file: String): String? {
            val stem = Regex("""[&*/:`<>?\\|"]""").replace(if ('.' in file.drop(1)) file.substringBeforeLast('.') else file, "_").trim()
            exact[stem.lowercase()]?.let { return it }
            // Pokemon games are "Version" here, and seldom in a folder.
            val all = byTitle[plain(stem)] ?: byTitle[plain(stem) + "version"] ?: return null
            // The game's own region first, then the ones most players know; the finished game over its demo.
            val mine = regions.filter { r -> tags.findAll(stem.lowercase()).any { r in it.value } }
            return all.minWithOrNull(compareBy({ odd.containsMatchIn(it) }, { f -> (mine + regions).indexOfFirst { it in f.lowercase() }.let { if (it < 0) 99 else it } }, { it.length }, { it }))
        }
    }

    /** A system's boxes by name, as tools/boxes/build.py lists them: names, then the fronts, backs and spines, each by region. */
    class Boxes(lines: List<String>) {
        private class Line(val sides: List<Map<Char, String>>)
        private val byTitle = HashMap<String, Line>()
        init {
            val all = lines.map { it.split('\t') }.filter { it.size == 4 }.map { c ->
                c[0].split('|') to Line(c.drop(1).map { side -> side.split(' ').filter { it.length > 2 && it[1] == ':' }.associate { it[0] to it.substring(2) } })
            }
            // A game's own name goes before what others are called elsewhere.
            for ((names, l) in all) plain(names[0]).let { if (it.isNotEmpty()) byTitle.putIfAbsent(it, l) }
            for ((names, l) in all) for (n in names.drop(1)) if (n.none { it.code > 0x2E7F }) plain(n).let { if (it.length > 2) byTitle.putIfAbsent(it, l) }
        }

        /** The pictures for a game called [file], by ES-DE's names for them. Each from the game's own region, or else the one most players know. */
        fun of(file: String): Map<String, String> {
            val stem = if ('.' in file.drop(1)) file.substringBeforeLast('.') else file; val want = plain(stem)
            val l = byTitle[want] ?: byTitle[want + "version"] ?: return emptyMap()
            val says = tags.findAll(stem.lowercase()).joinToString(" ") { it.value }
            val mine = when { "usa" in says || "world" in says -> 'u'; "europe" in says || "australia" in says || "germany" in says || "france" in says || "spain" in says || "italy" in says -> 'e'; "japan" in says -> 'j'; else -> 'u' }
            // All sides of one box, as far as they are there.
            val order = listOf(mine) + "uej".toList(); val front = order.firstOrNull { it in l.sides[0] }
            return SIDES.zip(l.sides).mapNotNull { (kind, side) -> (listOfNotNull(front) + order).firstNotNullOfOrNull { side[it] }?.let { kind to it } }.toMap()
        }
        companion object { val SIDES = listOf("covers", "backcovers", "spines") }
    }

    /** What the libretro project calls each system. */
    val libretro = mapOf(
        "gb" to "Nintendo - Game Boy", "gbc" to "Nintendo - Game Boy Color", "gba" to "Nintendo - Game Boy Advance", "nes" to "Nintendo - Nintendo Entertainment System",
        "snes" to "Nintendo - Super Nintendo Entertainment System", "n64" to "Nintendo - Nintendo 64", "nds" to "Nintendo - Nintendo DS", "3ds" to "Nintendo - Nintendo 3DS",
        "gc" to "Nintendo - GameCube", "wii" to "Nintendo - Wii", "mastersystem" to "Sega - Master System - Mark III", "megadrive" to "Sega - Mega Drive - Genesis",
        "gamegear" to "Sega - Game Gear", "dreamcast" to "Sega - Dreamcast", "psx" to "Sony - PlayStation", "ps2" to "Sony - PlayStation 2", "psp" to "Sony - PlayStation Portable",
        "pcengine" to "NEC - PC Engine - TurboGrafx 16", "atari2600" to "Atari - 2600", "lynx" to "Atari - Lynx", "ngp" to "SNK - Neo Geo Pocket Color", "wonderswan" to "Bandai - WonderSwan Color",
    )
    /** RetroAchievements' number for each system it has. */
    val achievements = mapOf("megadrive" to 1, "n64" to 2, "snes" to 3, "gb" to 4, "gba" to 5, "gbc" to 6, "nes" to 7, "pcengine" to 8, "mastersystem" to 11, "psx" to 12, "lynx" to 13,
        "ngp" to 14, "gamegear" to 15, "gc" to 16, "nds" to 18, "wii" to 19, "ps2" to 21, "atari2600" to 25, "dreamcast" to 40, "psp" to 41, "wonderswan" to 53)
}
