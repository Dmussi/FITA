package app.mussi.fita.core

/**
 * What FITA writes for RetroArch so that a game's own edges fill the black
 * bars: a shader of FITA's, the preset that turns it on for one core, and the
 * two settings it needs. Everything that was there can be put back.
 */
object Mirror {
    /** The folders RetroArch keeps for each core that draws flat pictures, and the shape of
     *  its screen where the picture's size doesn't tell (1: a 4:3 television). */
    val cores: Map<String, Int> = linkedMapOf(
        "mGBA" to 0, "gpSP" to 0, "VBA-M" to 0, "Gambatte" to 0, "SameBoy" to 0, "FCEUmm" to 1, "Nestopia" to 1, "Mesen" to 1,
        "Snes9x" to 1, "bsnes" to 1, "Mesen-S" to 1, "Genesis Plus GX" to 0, "PicoDrive" to 0, "Gearsystem" to 0,
        "PCSX-ReARMed" to 1, "SwanStation" to 1, "Beetle PSX HW" to 1, "Beetle PCE Fast" to 1, "Beetle PCE" to 1, "Stella" to 1,
        "Handy" to 0, "Beetle Lynx" to 0, "Beetle NeoPop" to 0, "Beetle WonderSwan" to 0,
    )
    /** FITA's own folder beside the cores', and what goes in it. */
    const val HOME = "fita"
    val files = listOf("fita-mirror.slangp", "fita-mirror.slang", "fita-mirror.glslp", "fita-mirror.glsl")
    /** For the vulkan and glcore drivers, and for gl. */
    val kinds = listOf("slangp", "glslp")

    enum class Light(val label: String, val value: String) { DIM("Dim", "0.40"), MEDIUM("Medium", "0.55"), BRIGHT("Bright", "0.80") }
    enum class Line(val label: String, val value: String) { NONE("None", "0.0"), THIN("Thin", "4.0"), WIDE("Wide", "8.0") }
    enum class Grid(val label: String, val value: String) { OFF("Off", "0.0"), SOFT("Soft", "0.50"), STRONG("Strong", "0.90") }

    fun preset(core: String, kind: String, light: Light, line: Line, grid: Grid) =
        "#reference \"../$HOME/fita-mirror.$kind\"\nFM_LIGHT = \"${light.value}\"\nFM_LINE = \"${line.value}\"\nFM_GRID = \"${grid.value}\"\nFM_SHAPE = \"${cores.getValue(core)}.0\"\n"
    /** One of ours, also after the player changed and saved it in RetroArch. */
    fun ours(preset: String) = "fita-mirror" in preset

    /** The shader fits the game itself, so RetroArch gives it the whole screen. */
    private val needs = linkedMapOf("aspect_ratio_index" to "24", "video_scale_integer" to "false")
    private fun key(line: String) = line.substringBefore('=', "").trim()
    private fun value(line: String) = line.substringAfter('=').trim().trim('"')

    /** A core's own settings, [old] or none, with ours in them. */
    fun with(old: String?): String {
        val left = LinkedHashMap(needs)
        val lines = old.orEmpty().lines().dropLastWhile { it.isBlank() }.mapNotNull { l -> val k = key(l); if (k !in needs) l else left.remove(k)?.let { "$k = \"$it\"" } }
        return (lines + left.map { (k, v) -> "$k = \"$v\"" }).joinToString("\n", postfix = "\n")
    }
    /** The settings as they are [now] without ours: the [old] values are back, and what the player
     *  changed since stays. Null when nothing is left to keep. */
    fun without(now: String, old: String?): String? {
        val before = old.orEmpty().lines().filter { key(it) in needs }.associateBy(::key)
        val lines = now.lines().dropLastWhile { it.isBlank() }.mapNotNull { l -> val k = key(l); if (k in needs && value(l) == needs[k]) before[k] else l }
        return if (lines.all { it.isBlank() }) null else lines.joinToString("\n", postfix = "\n")
    }
}
