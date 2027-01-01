package app.mussi.fita.core

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * RetroArch's own shaders, put in front of FITA's: the chosen one draws the
 * game, and FITA's draws that in the middle of the screen, with the clean
 * picture reflected beside it. A preset is a list of passes ("shader0",
 * "scale0") and settings, which can build on other presets.
 */
object Slang {
    /** Where the shaders come from: the libretro project's, as they were when FITA tried them. */
    const val VERSION = "3f4b8a3570d77de3f954effe053f62e855350885"
    fun address(path: String) = "https://raw.githubusercontent.com/libretro/slang-shaders/$VERSION/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** "crt/crt-geom-deluxe.slangp" is "crt geom deluxe", in a list of its folder's. */
    fun name(path: String) = path.substringAfter('/').removeSuffix(".slangp").replace('-', ' ').replace('_', ' ').replace("/", " / ")
    fun kind(path: String) = path.substringBefore('/').let { k -> when (k) { "crt", "ntsc", "vhs", "pal", "nes_raw_palette" -> k.replace('_', ' ').uppercase()
        "presets" -> "Combinations"; "misc" -> "Colors and More"; else -> k.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } } }

    private val PASS = listOf("shader", "alias", "filter_linear", "wrap_mode", "mipmap_input", "frame_count_mod", "float_framebuffer", "srgb_framebuffer",
        "scale_type", "scale_type_x", "scale_type_y", "scale", "scale_x", "scale_y")
    private val numbered = Regex("(" + PASS.joinToString("|") + ")(\\d+)")
    private val reference = Regex("^\\s*#reference\\s+\"?([^\"\\r\\n]+?)\"?\\s*$")
    private val include = Regex("^\\s*#\\s*(?:pragma\\s+)?include\\s+\"([^\"]+)\"", RegexOption.MULTILINE)

    /** [path] as seen from the file [from], in the shaders' own folder. */
    fun beside(from: String, path: String): String {
        val at = ArrayList(from.split('/').dropLast(1))
        for (p in path.trim().replace('\\', '/').split('/')) when (p) { "", "." -> {}; ".." -> { require(at.isNotEmpty()) { "$path is outside the shaders." }; at.removeAt(at.size - 1) }; else -> at.add(p) }
        return at.joinToString("/")
    }
    private fun settings(text: String): Map<String, String> {
        val all = LinkedHashMap<String, String>()
        for (l in text.lineSequence()) {
            val line = l.trim(); if (line.isEmpty() || line[0] == '#' || line.startsWith("//") || '=' !in line) continue
            val key = line.substringBefore('=').trim(); val v = line.substringAfter('=').trim()
            // The first of two counts, as in RetroArch.
            all.putIfAbsent(key, if (v.startsWith('"')) v.drop(1).substringBefore('"') else v.split(' ', '\t').first())
        }
        return all
    }
    fun references(text: String): List<String> = text.lineSequence().mapNotNull { reference.find(it)?.groupValues?.get(1) }.toList()
    private fun textures(all: Map<String, String>) = all["textures"].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() && it in all }

    /** The preset at [path] as one list, everything it builds on in it, and every file named from the shaders' folder. */
    fun flat(path: String, read: (String) -> String, depth: Int = 0): Map<String, String> {
        check(depth < 16) { "This shader refers to itself." }
        val text = read(path); val all = LinkedHashMap<String, String>()
        for (r in references(text)) all.putAll(flat(beside(path, r), read, depth + 1))
        val own = LinkedHashMap(settings(text))
        for (k in own.keys.toList()) if (Regex("shader\\d+").matches(k) || k in textures(own) || (k in textures(all) && '/' in own.getValue(k))) own[k] = beside(path, own.getValue(k))
        all.putAll(own)
        return all
    }

    /** What the files in [some] need beside themselves: presets, passes, pictures and included code. */
    fun needs(path: String, bytes: ByteArray): List<String> = when (path.substringAfterLast('.').lowercase()) {
        "slangp" -> { val text = bytes.toString(Charsets.UTF_8); val own = settings(text)
            references(text).map { beside(path, it) } + own.filterKeys { Regex("shader\\d+").matches(it) || it in textures(own) }.values.map { beside(path, it) } }
        "slang", "inc", "h" -> include.findAll(bytes.toString(Charsets.UTF_8)).map { beside(path, it.groupValues[1]) }.toList()
        else -> emptyList()
    }

    private val number = Regex("Pass(Output|Feedback)\\d")
    private val setting = Regex("^\\s*#pragma\\s+parameter\\s+(\\w+)\\s+(\"[^\"]*\")\\s+(.*)$", RegexOption.MULTILINE)
    /** Why RetroArch couldn't draw these [shaders] one after the other, or null. [read] gets a shader and a file of it. */
    fun clash(shaders: List<String>, read: (String, String) -> ByteArray): String? {
        val known = HashMap<String, Pair<String, Set<String>>>()
        for ((i, p) in shaders.withIndex()) {
            val own = HashMap<String, HashSet<String>>(); val seen = LinkedHashSet<String>(); var next = listOf(p)
            while (next.isNotEmpty()) next = next.filter(seen::add).flatMap { f ->
                val b = read(p, f)
                if (f.substringAfterLast('.').lowercase() in setOf("slang", "inc", "h")) {
                    val text = b.toString(Charsets.UTF_8)
                    // Passes get other numbers when a shader goes before them.
                    if (i > 0 && number.containsMatchIn(text)) return "${name(p)} only works as the first shader."
                    for (m in setting.findAll(text)) own.getOrPut(m.groupValues[1]) { HashSet() } += m.groupValues[2] + m.groupValues[3].substringBefore("//").trim().split(Regex("\\s+")).map { it.toFloatOrNull() ?: it }
                }
                needs(f, b)
            }.filter { it !in seen }
            for ((id, how) in own) known.put(id, p to how)?.let { (other, was) -> if (was.none { it in how }) return "${name(other)} and ${name(p)} can't be combined." }
        }
        return null
    }

    /** One setting of a shader that can be moved: where it starts, its ends, and how far it goes at once. */
    class Knob(val id: String, val name: String, val start: Float, val low: Float, val high: Float, val step: Float) {
        private val digits = step.toBigDecimal().stripTrailingZeros().scale().coerceIn(0, 4)
        fun says(v: Float): String = "%.${digits}f".format(java.util.Locale.US, v)
        /** The nearest place it can have. Where it started is one, even between two steps. */
        fun near(v: Float): Float {
            val to = (low + ((v - low) / step).roundToInt() * step).coerceIn(low, high)
            return if (kotlin.math.abs(v - start) < step / 2) start else says(to).toFloat().coerceIn(low, high)
        }
        fun at(start: Float) = Knob(id, name, start.coerceIn(low, high), low, high, step)
    }
    /** The settings in a shader's code. Some are only headings in RetroArch's menu. */
    fun knobs(code: String): List<Knob> = setting.findAll(code).mapNotNull { m ->
        val n = m.groupValues[3].substringBefore("//").trim().split(Regex("\\s+")).mapNotNull { it.toFloatOrNull() }
        val name = m.groupValues[2].trim('"').trim().replace(Regex("\\s+"), " ")
        if (n.size < 3 || n[2] <= n[1] || name.none(Char::isLetterOrDigit) || name.startsWith("==") || name.startsWith("--") || name.startsWith("[")) null
        else Knob(m.groupValues[1], name, n[0].coerceIn(n[1], n[2]), n[1], n[2], n.getOrNull(3)?.takeIf { it > 0 && it <= n[2] - n[1] } ?: ((n[2] - n[1]) / 20))
    }.toList()

    /** How large FITA's shader draws a game of this [shape] on a screen of [wide] by [tall]. The same sum as in the shader.
     *  With [lines], only whole times that many. */
    fun size(wide: Int, tall: Int, shape: Float, lines: Int = 0): Pair<Int, Int> { var h = min(tall.toFloat(), wide / shape); if (lines > 0) h = maxOf(1f, floor(h / lines + .001f)) * lines; return floor(h * shape + .5f).toInt() to floor(h + .5f).toInt() }

    /** One of the chosen shaders: its preset (flat), and the folder its files are in. */
    class Part(val path: String, val flat: Map<String, String>, val home: String)
    /** Shaders that draw a screen's own lines or dots, and so want the size the game has on the screen. */
    private fun drawsScreen(path: String) = path.substringBefore('/').let { it == "crt" || it == "scanlines" || it == "handheld" && !path.startsWith("handheld/color-mod/") }

    /**
     * The chosen presets' passes in their order, then FITA's as the last one. What they would
     * draw as large as the screen gets the size the game has there, or its lines wouldn't fit.
     */
    fun before(parts: List<Part>, size: Pair<Int, Int>, mirror: String, ours: List<String>): String {
        val out = StringBuilder(); val aliases = HashMap<String, String>()
        fun put(k: String, v: String) { out.append("$k = \"$v\"\n") }
        var at = 0; val pictures = LinkedHashMap<String, String>(); val rest = LinkedHashMap<String, String>()
        for ((order, part) in parts.withIndex()) {
            val flat = part.flat; val n = flat["shaders"]?.toIntOrNull() ?: error("${name(part.path)} has no passes.")
            check(n > 0 && at + n <= 63) { "That's too many passes. Take a shader out." }
            for (i in 0 until n) {
                val to = at + i
                put("shader$to", part.home + (flat["shader$i"] ?: error("${name(part.path)} misses a pass.")))
                flat["alias$i"]?.takeIf { it.isNotEmpty() }?.let { a -> aliases.put(a, part.path)?.let { other -> error(if (other == part.path) "${name(part.path)} can't be used twice." else "${name(other)} and ${name(part.path)} can't be combined.") } }
                for (k in PASS) if (k != "shader" && !k.startsWith("scale")) flat["$k$i"]?.let { put("$k$to", it) }
                val both = flat["scale_type$i"]
                var x = both ?: flat["scale_type_x$i"]; var y = both ?: flat["scale_type_y$i"]
                if (x == null && y == null) {
                    // Without a size the last one of all fills the screen, and any other stays as small as what it gets.
                    if (i < n - 1 || (order < parts.size - 1 && !drawsScreen(part.path))) continue
                    x = "viewport"; y = "viewport"
                }
                for ((d, type, whole) in listOf(Triple("x", x ?: "source", size.first), Triple("y", y ?: "source", size.second))) {
                    val by = flat["scale$i"] ?: flat["scale_$d$i"]
                    if (type == "viewport") { put("scale_type_$d$to", "absolute"); put("scale_$d$to", ((by?.toFloatOrNull() ?: 1f) * whole).roundToInt().coerceAtLeast(1).toString()) }
                    else { put("scale_type_$d$to", type); put("scale_$d$to", by ?: "1.0") }
                }
            }
            at += n
            // Two shaders with one name for a picture share the first one's, as in RetroArch. Of a setting the last one counts.
            val mine = textures(flat).filter { it !in pictures }
            for (t in mine) pictures[t] = part.home + flat.getValue(t)
            val taken = textures(flat).filter { it !in mine }
            for ((k, v) in flat) if (k != "shaders" && k != "feedback_pass" && k != "textures" && !numbered.matches(k) && k !in pictures && taken.none { k == "${it}_linear" || k == "${it}_mipmap" || k == "${it}_wrap_mode" }) rest[k] = v
        }
        put("shader$at", mirror); put("filter_linear$at", "true"); put("wrap_mode$at", "clamp_to_edge"); put("scale_type$at", "viewport"); put("scale$at", "1.0")
        if (pictures.isNotEmpty()) put("textures", pictures.keys.joinToString(";"))
        for ((k, v) in pictures + rest) put(k, v)
        for (l in ours) out.append(l).append('\n')
        return "shaders = \"${at + 1}\"\n$out"
    }
}
