package app.mussi.fita.core

/** Which files are a game's saves. Emulators name them after the game's own file. */
object SaveNames {
    /** Pictures of save states, and things that are never a save. */
    private val not = setOf("png", "jpg", "jpeg", "bmp", "webp", "zip", "7z", "txt", "cht", "cfg", "opt", "xml", "ips", "bps", "ups", "xdelta", "tmp", "bak", "log", "nfo", "pdf", "lrtl")
    private val cardNumber = Regex("""_\d{1,2}\.[A-Za-z0-9]+$""")

    fun stem(file: String) = file.substringAfterLast('/').let { if ('.' in it.drop(1)) it.substringBeforeLast('.') else it }

    /**
     * [name] is a save of the game whose file is [game]: "Orbit.srm",
     * "Orbit.state1", "Orbit.state.auto", "Orbit_1.mcd". The game itself and
     * its other copies ([games]: its system's kinds of file) never are.
     */
    fun ofGame(name: String, game: String, games: Set<String>): Boolean {
        val stem = stem(game)
        if (stem.isBlank() || !name.startsWith(stem, true) || name.equals(game, true)) return false
        val rest = name.substring(stem.length)
        val kind = name.substringAfterLast('.', "").lowercase()
        if (kind.isEmpty() || kind in not || kind in games) return false
        return rest.startsWith(".") || cardNumber.matches(rest)
    }

    /** Syncthing keeps both when two devices changed a file: this is the other one. */
    class Conflict(val original: String, val day: String, val time: String, val device: String)
    private val conflict = Regex("""^(.+)\.sync-conflict-(\d{8})-(\d{6})-([A-Z2-7]{7})(\.[^.]+)?$""")
    fun conflict(name: String): Conflict? = conflict.matchEntire(name)?.destructured?.let { (a, day, time, device, end) -> Conflict(a + end, day, time, device) }

    /** Of the times snapshots were taken, those to let go: the oldest past [keep]. */
    fun old(times: List<Long>, keep: Int): List<Long> = times.sortedDescending().drop(keep)

    /** A folder of Syncthing's that holds [path], or lies inside it. */
    fun touches(folder: String, path: String): Boolean {
        fun clean(s: String) = s.replace("/sdcard", "/storage/emulated/0").trimEnd('/').lowercase() + "/"
        val a = clean(folder); val b = clean(path)
        return a.length > 1 && b.length > 1 && (a.startsWith(b) || b.startsWith(a))
    }

    fun size(bytes: Long) = if (bytes < 1024) "$bytes B" else if (bytes < 1024 * 1024) "${(bytes + 512) / 1024} KB" else "${(bytes * 10 / 1024 / 1024) / 10.0} MB"
}
