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

    enum class Light(val label: String, val value: String) { DIM("Dim", "0.40"), MEDIUM("Medium", "0.55"), BRIGHT("Bright", "0.80"), OFF("Off", "0.0") }
    enum class Line(val label: String, val value: String) { NONE("None", "0.0"), THIN("Thin", "4.0"), WIDE("Wide", "8.0") }
    /** Where the game is when it isn't as tall as the screen. */
    enum class Place(val label: String, val value: String) { MIDDLE("Middle", "0.5"), TOP("Top", "0.0"), BOTTOM("Bottom", "1.0") }
    enum class Strength(val label: String, val value: String) { SOFT("Soft", "0.40"), MEDIUM("Medium", "0.65"), STRONG("Strong", "0.90") }
    /** The screen a system's games are seen on. */
    enum class Look(val label: String, val about: String, val value: Int) {
        NONE("None", "Clean pixels", 0), GRID("Grid", "Thin lines between pixels", 1), DOTS("Dots", "Round pixels, like an old handheld", 2),
        LCD("LCD", "Red, green and blue stripes", 3), LINES("Scanlines", "Dark lines across the picture", 4), CRT("CRT", "An old television", 5),
    }
    /** Systems with a screen of their own. The others were played on a television. */
    val handhelds = setOf("gb", "gbc", "gba", "gamegear", "lynx", "ngp", "wonderswan")
    /** Width by height of what a system's games are drawn as, in the end. */
    fun shape(system: String): Float = when (system) { "gba" -> 1.5f; "gb", "gbc", "gamegear" -> 160f / 144; "lynx" -> 160f / 102; "ngp" -> 160f / 152; "wonderswan" -> 224f / 144; else -> 4f / 3 }
    /** How many lines its games usually have. */
    fun lines(system: String): Int = when (system) { "gba" -> 160; "gb", "gbc", "gamegear", "wonderswan" -> 144; "lynx" -> 102; "ngp" -> 152; "mastersystem" -> 192; "psx" -> 240; "atari2600" -> 210; else -> 224 }
    /** RetroArch's cores, from the names of their files to those of their folders. */
    private val folders = mapOf(
        "mgba" to "mGBA", "gpsp" to "gpSP", "vbam" to "VBA-M", "gambatte" to "Gambatte", "sameboy" to "SameBoy", "fceumm" to "FCEUmm", "nestopia" to "Nestopia", "mesen" to "Mesen",
        "snes9x" to "Snes9x", "bsnes" to "bsnes", "mesen-s" to "Mesen-S", "genesis_plus_gx" to "Genesis Plus GX", "picodrive" to "PicoDrive", "gearsystem" to "Gearsystem",
        "pcsx_rearmed" to "PCSX-ReARMed", "swanstation" to "SwanStation", "mednafen_psx_hw" to "Beetle PSX HW", "mednafen_pce_fast" to "Beetle PCE Fast", "mednafen_pce" to "Beetle PCE",
        "stella" to "Stella", "handy" to "Handy", "mednafen_lynx" to "Beetle Lynx", "mednafen_ngp" to "Beetle NeoPop", "mednafen_wswan" to "Beetle WonderSwan",
    )
    fun folder(core: String): String? = folders[core]
    val coreFolders: Set<String> get() = folders.values.toSet()
    fun foldersOf(system: GameSystem): List<String> = system.cores.mapNotNull(::folder)
    /** The systems FITA's shader draws. */
    val systems: List<GameSystem> = Systems.all.filter { foldersOf(it).isNotEmpty() }
    /** Whose look a core has until a game of another system starts: the one it is the usual core of. */
    fun mainOf(folder: String): GameSystem = systems.firstOrNull { foldersOf(it).first() == folder } ?: systems.first { folder in foldersOf(it) }

    fun preset(core: String, kind: String, light: Light, line: Line, place: Place, whole: Boolean, look: Look, strength: Strength) =
        "#reference \"../$HOME/fita-mirror.$kind\"\n" + settings(core, light, line, place, whole, look, strength).joinToString("\n", postfix = "\n")
    private fun settings(core: String, light: Light, line: Line, place: Place, whole: Boolean, look: Look, strength: Strength) = listOf("FM_LIGHT = \"${light.value}\"", "FM_LINE = \"${line.value}\"", "FM_PLACE = \"${place.value}\"", "FM_WHOLE = \"${if (whole) "1.0" else "0.0"}\"",
        "FM_LOOK = \"${maxOf(1, look.value)}.0\"", "FM_GRID = \"${if (look == Look.NONE) "0.0" else strength.value}\"", "FM_SHAPE = \"${cores.getValue(core)}.0\"")
    /** The same as numbers, for FITA to draw with it. No look yet. */
    fun values(core: String, light: Light, line: Line, place: Place, whole: Boolean): Map<String, Float> =
        settings(core, light, line, place, whole, Look.NONE, Strength.SOFT).associate { key(it) to value(it).toFloat() }
    /** FITA's shader where the bars stay black: [look] on the game, in the place RetroArch gives it. [file] is the shader's preset. */
    fun alone(file: String, look: Look, strength: Strength) = "#reference \"$file\"\nFM_LINE = \"0.0\"\nFM_LIGHT = \"0.0\"\nFM_SHAPE = \"3.0\"\nFM_LOOK = \"${maxOf(1, look.value)}.0\"\nFM_GRID = \"${if (look == Look.NONE) "0.0" else strength.value}\"\n"
    /** Where the shader puts a game of [w] by [h] on a screen: left, top, width, height. As its own code does. */
    fun fit(w: Int, h: Int, roomW: Int, roomH: Int, values: Map<String, Float>): IntArray {
        val s = values["FM_SHAPE"] ?: 0f; if (s > 2.5f) return intArrayOf(0, 0, roomW, roomH)
        var shape = w.toFloat() / h; if (if (s > 1.5f) false else if (s > 0.5f) true else h > 191 && shape > 1f && kotlin.math.abs(shape - 1.7778f) > 0.06f) shape = 4f / 3
        var tall = minOf(roomH.toFloat(), roomW / shape); if ((values["FM_WHOLE"] ?: 0f) > 0.5f) tall = maxOf(1f, kotlin.math.floor(tall / h + 0.001f)) * h
        val gw = kotlin.math.floor(tall * shape + 0.5f).toInt(); val gh = kotlin.math.floor(tall + 0.5f).toInt()
        return intArrayOf((roomW - gw) / 2, ((roomH - gh) * (values["FM_PLACE"] ?: 0.5f)).toInt(), gw, gh)
    }
    /** Where RetroArch's own shaders go, in FITA's folder. */
    const val SHADERS = "slang"
    /** The same with RetroArch's own shaders on the game, and [look] on top of them. Each comes with its preset
     *  (Slang.flat) and the folder its files are in: RetroArch's own and downloaded ones aren't mixed. */
    fun preset(core: String, light: Light, line: Line, place: Place, whole: Boolean, look: Look, strength: Strength, shaders: List<Triple<String, Map<String, String>, String>>, size: Pair<Int, Int>) =
        Slang.before(shaders.map { (path, flat, from) -> Slang.Part(path, flat, "../$HOME/$SHADERS/$from/") }, size, "../$HOME/fita-mirror.slang", settings(core, light, line, place, whole, look, strength))
    /** What can be moved in FITA's own part: on every game, whatever shader is on it. */
    fun knobs(look: Look, strength: Strength): List<Slang.Knob> = listOfNotNull(
        if (look == Look.NONE) null else Slang.Knob("FM_GRID", "${look.label}, Strength", strength.value.toFloat(), 0.05f, 1f, 0.05f),
        Slang.Knob("FM_COLOR", "Color", 1f, 0f, 2f, 0.05f), Slang.Knob("FM_SHADOWS", "Shadows", 0f, -1f, 1f, 0.05f), Slang.Knob("FM_WARM", "Warmth", 0f, -1f, 1f, 0.05f))
    /** [preset] with the player's own [values] in it, in place of those that were there. */
    fun tuned(preset: String, values: Map<String, String>): String =
        if (values.isEmpty()) preset else preset.lines().dropLastWhile { it.isBlank() }.filter { key(it) !in values }.plus(values.map { (k, v) -> "$k = \"$v\"" }).joinToString("\n", postfix = "\n")

    /** One of ours, also after the player changed and saved it in RetroArch. */
    fun ours(preset: String) = "fita-mirror" in preset

    /** The shader fits the game itself, so RetroArch gives it the whole screen. A new RetroArch has its shaders switched off. */
    private val needs = linkedMapOf("aspect_ratio_index" to "24", "video_scale_integer" to "false", "video_shader_enable" to "true", "auto_shaders_enable" to "true")
    /** What draws the picture. RetroArch's own shaders don't work with "gl", which a new RetroArch starts with. */
    enum class Driver(val label: String, val value: String?) { VULKAN("Vulkan", "vulkan"), GLCORE("GL Core", "glcore"), OWN("RetroArch's Choice", null) }
    private const val DRIVER = "video_driver"
    private fun ours(key: String, value: String) = needs[key] == value || (key == DRIVER && Driver.entries.any { it.value == value })
    private fun key(line: String) = line.substringBefore('=', "").trim()
    private fun value(line: String) = line.substringAfter('=').trim().trim('"')

    /** A core's own settings, [old] or none, with ours in them. */
    fun with(old: String?, driver: Driver = Driver.OWN): String {
        val needs = LinkedHashMap(needs).apply { driver.value?.let { put(DRIVER, it) } }; val left = LinkedHashMap(needs)
        val lines = old.orEmpty().lines().dropLastWhile { it.isBlank() }.mapNotNull { l -> val k = key(l); if (k !in needs) l else left.remove(k)?.let { "$k = \"$it\"" } }
        return (lines + left.map { (k, v) -> "$k = \"$v\"" }).joinToString("\n", postfix = "\n")
    }
    /** The settings as they are [now] without ours: the [old] values are back, and what the player
     *  changed since stays. Null when nothing is left to keep. */
    fun without(now: String, old: String?): String? {
        val before = old.orEmpty().lines().filter { key(it) in needs || key(it) == DRIVER }.associateBy(::key)
        val lines = now.lines().dropLastWhile { it.isBlank() }.mapNotNull { l -> val k = key(l); if (ours(k, value(l))) before[k] else l }
        return if (lines.all { it.isBlank() }) null else lines.joinToString("\n", postfix = "\n")
    }
}
