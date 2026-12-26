package app.mussi.fita.core

/** A game's club writes the consoles in its own words. */
object Club {
    private val consoles = mapOf(
        "snes" to "snes", "supernintendo" to "snes", "superfamicom" to "snes", "nes" to "nes", "famicom" to "nes", "gb" to "gb", "gameboy" to "gb", "gbc" to "gbc", "gameboycolor" to "gbc",
        "gba" to "gba", "gameboyadvance" to "gba", "n64" to "n64", "nintendo64" to "n64", "ds" to "nds", "nds" to "nds", "nintendods" to "nds", "3ds" to "3ds", "nintendo3ds" to "3ds",
        "gamecube" to "gc", "nintendogamecube" to "gc", "gc" to "gc", "ngc" to "gc", "wii" to "wii", "genesis" to "megadrive", "segagenesis" to "megadrive", "megadrive" to "megadrive", "genesismegadrive" to "megadrive",
        "mastersystem" to "mastersystem", "segamastersystem" to "mastersystem", "gamegear" to "gamegear", "segagamegear" to "gamegear", "dreamcast" to "dreamcast", "segadreamcast" to "dreamcast",
        "playstation" to "psx", "playstation1" to "psx", "ps1" to "psx", "psx" to "psx", "psone" to "psx", "ps2" to "ps2", "playstation2" to "ps2", "psp" to "psp", "playstationportable" to "psp",
        "turbografx16" to "pcengine", "pcengine" to "pcengine", "tg16" to "pcengine", "atari2600" to "atari2600", "atarilynx" to "lynx", "lynx" to "lynx",
        "neogeopocket" to "ngp", "neogeopocketcolor" to "ngp", "ngpc" to "ngp", "wonderswan" to "wonderswan", "wonderswancolor" to "wonderswan",
    )
    fun system(console: String): String? = consoles[console.lowercase().filter { it.isLetterOrDigit() }]

    /** The player's own copy of [title]: on one of the [on] consoles, or on any. */
    fun <T> mine(library: List<T>, title: String, on: List<String>, system: (T) -> String, name: (T) -> String): T? {
        val ids = on.mapNotNull(::system).toSet()
        return Names.pick(library.filter { system(it) in ids }, title, name) ?: library.firstOrNull { Names.plain(name(it)) == Names.plain(title) && Names.plain(title).isNotEmpty() }
    }
}
