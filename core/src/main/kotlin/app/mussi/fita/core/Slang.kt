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

    /** How large FITA's shader draws a game of this [shape] on a screen of [wide] by [tall]. The same sum as in the shader. */
    fun size(wide: Int, tall: Int, shape: Float): Pair<Int, Int> { val h = min(tall.toFloat(), wide / shape); return floor(h * shape + .5f).toInt() to floor(h + .5f).toInt() }

    /**
     * The chosen preset's passes, then FITA's as the last one. What the chosen one would
     * draw as large as the screen gets the size the game has there, or its lines wouldn't fit.
     */
    fun before(flat: Map<String, String>, size: Pair<Int, Int>, home: String, mirror: String, ours: List<String>): String {
        val n = flat["shaders"]?.toIntOrNull() ?: error("This shader has no passes.")
        check(n in 1..63) { "This shader has too many passes." }
        val out = StringBuilder("shaders = \"${n + 1}\"\n")
        fun put(k: String, v: String) { out.append("$k = \"$v\"\n") }
        for (i in 0 until n) {
            put("shader$i", home + (flat["shader$i"] ?: error("This shader misses a pass.")))
            for (k in PASS) if (k != "shader" && !k.startsWith("scale")) flat["$k$i"]?.let { put("$k$i", it) }
            val both = flat["scale_type$i"]
            var x = both ?: flat["scale_type_x$i"]; var y = both ?: flat["scale_type_y$i"]
            if (x == null && y == null) { if (i < n - 1) continue; x = "viewport"; y = "viewport" }
            for ((d, type, whole) in listOf(Triple("x", x ?: "source", size.first), Triple("y", y ?: "source", size.second))) {
                val by = flat["scale$i"] ?: flat["scale_$d$i"]
                if (type == "viewport") { put("scale_type_$d$i", "absolute"); put("scale_$d$i", ((by?.toFloatOrNull() ?: 1f) * whole).roundToInt().coerceAtLeast(1).toString()) }
                else { put("scale_type_$d$i", type); put("scale_$d$i", by ?: "1.0") }
            }
        }
        put("shader$n", mirror); put("filter_linear$n", "true"); put("wrap_mode$n", "clamp_to_edge"); put("scale_type$n", "viewport"); put("scale$n", "1.0")
        val pictures = textures(flat)
        for ((k, v) in flat) if (k != "shaders" && k != "feedback_pass" && !numbered.matches(k)) put(k, if (k in pictures) home + v else v)
        for (l in ours) out.append(l).append('\n')
        return out.toString()
    }
}
