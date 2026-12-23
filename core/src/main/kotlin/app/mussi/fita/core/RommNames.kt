package app.mussi.fita.core

/** What RomM calls things, and what FITA does. */
object RommNames {
    /** RomM's names that aren't a folder name FITA knows already. */
    private val others = mapOf("fds" to "nes", "sfam" to "snes", "new-nintendo-3ds" to "3ds", "nintendo-dsi" to "nds",
        "turbografx-cd" to "pcengine", "neo-geo-pocket-color" to "ngp", "ps" to "psx", "sega-master-system" to "mastersystem", "genesis-slash-megadrive" to "megadrive")

    fun system(vararg names: String): GameSystem? = names.firstNotNullOfOrNull { n -> if (n.isBlank()) null else others[n.lowercase()]?.let { Systems[it] } ?: Systems.ofFolder(n) }

    private val tag = Regex("""\s*\[\d{4}-\d{2}-\d{2}[ _T]\d{2}[-:]\d{2}[-:]\d{2}[^\]]*]""")
    /** A save kept as "Orbit [2026-12-23_10-15-00].srm" for the ROM [rom], by the name it has beside [stem]'s other saves. */
    fun save(name: String, rom: String, stem: String): String {
        val plain = name.replace(tag, "")
        val r = SaveNames.stem(rom)
        return stem + if (r.isNotEmpty() && plain.startsWith("$r.", true)) plain.substring(r.length) else plain.substring(SaveNames.stem(plain).length)
    }

    /** A name every card can hold, and never a way out of its folder. */
    fun safe(name: String): String = name.substringAfterLast('/').substringAfterLast('\\').map { if (it < ' ' || it in "\"*:<>?|") '_' else it }.joinToString("").trim().trimEnd('.').let { if (it.isEmpty() || it.startsWith(".")) "_$it" else it }

    /** At home or on a private network, where a server seldom has https. */
    fun home(host: String): Boolean {
        val h = host.lowercase()
        val ip = h.split('.').map { it.toIntOrNull() ?: -1 }
        if (ip.size == 4 && ip.all { it in 0..255 }) return ip[0] == 10 || ip[0] == 127 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31 || ip[0] == 100 && ip[1] in 64..127
        return h.isNotEmpty() && h.none { it == ':' || it == '[' } && ('.' !in h && h.any { it.isLetter() } || listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".ts.net").any(h::endsWith))
    }

    private val shape = Regex("""^(?:(https?)://)?([A-Za-z0-9_.-]+)(?::(\d{1,5}))?(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)
    /** Where the server may be, the safest first. Empty: not an address, or one that isn't safe. */
    fun addresses(typed: String): List<String> {
        val (kind, host, port) = shape.matchEntire(typed.trim())?.destructured ?: return emptyList()
        val at = host.lowercase() + if (port.isEmpty()) "" else ":$port"
        return when (kind.lowercase()) { "https" -> listOf("https://$at"); "http" -> if (home(host)) listOf("http://$at") else emptyList(); else -> listOf("https://$at") + if (home(host)) listOf("http://$at") else emptyList() }
    }
}
