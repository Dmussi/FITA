package app.mussi.fita

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import app.mussi.fita.core.Names
import app.mussi.fita.core.Titles
import org.json.JSONObject
import java.io.File

/**
 * Covers and screenshots for games that have none, from the libretro
 * project's collection. No account needed. The player's own artwork always
 * comes first; these are kept in FITA's storage.
 */
object Covers {
    private val kinds = listOf("covers" to "Named_Boxarts", "screenshots" to "Named_Snaps", "titlescreens" to "Named_Titles")
    private fun dir(context: Context, system: String, kind: String) = File(context.filesDir, "art/$system/$kind")

    /** What was fetched before, as the library names it. */
    fun mine(context: Context, system: String): Map<String, Map<String, Uri>> = Library.ART.associateWith { kind ->
        dir(context, system, kind).listFiles().orEmpty().filter { it.name.endsWith(".png") }.associate { it.name.removeSuffix(".png") to Uri.fromFile(it) }
    }.filterValues { it.isNotEmpty() }

    /** What the player picked by name: it goes before all the rest, their own folder too. */
    fun picked(context: Context, system: String): Map<String, Map<String, Uri>> = Library.ART.associateWith { kind ->
        dir(context, system, "picked/$kind").listFiles().orEmpty().filter { it.name.endsWith(".png") }.associate { it.name.removeSuffix(".png") to Uri.fromFile(it) }
    }.filterValues { it.isNotEmpty() }
    fun isPicked(context: Context, game: Game) = Library.ART.any { File(dir(context, game.system.id, "picked/$it"), Titles.key(game.file) + ".png").isFile }
    /** Whose artwork was picked, there: its manual is that game's too. */
    private fun ids(context: Context) = context.getSharedPreferences("picked", Context.MODE_PRIVATE)
    fun pickedId(context: Context, game: Game): String? = ids(context).getString(game.key, null)
    fun pickId(context: Context, game: Game, id: String) { ids(context).edit().putString(game.key, id).apply(); manual(context, game).delete() }
    fun unpickAll(context: Context, game: Game) { unpick(context, game); ids(context).edit().remove(game.key).apply(); manual(context, game).delete() }

    /** Where FITA keeps a manual it fetched. */
    fun manual(context: Context, game: Game) = File(dir(context, game.system.id, "manuals").apply { mkdirs() }, Titles.key(game.file) + ".pdf")
    fun manuals(context: Context, system: String): Map<String, Uri> = dir(context, system, "manuals").listFiles().orEmpty().filter { it.name.endsWith(".pdf") }.associate { it.name.removeSuffix(".pdf") to Uri.fromFile(it) }

    fun unpick(context: Context, game: Game, kinds: Collection<String> = Library.ART) { for (k in kinds) File(dir(context, game.system.id, "picked/$k"), Titles.key(game.file) + ".png").delete() }

    /** A picture of a game from elsewhere, in place of what FITA had. */
    fun save(context: Context, game: Game, kind: String, bytes: ByteArray, picked: Boolean = false): Uri? {
        if (!Scraper.picture(bytes)) return null
        val folder = dir(context, game.system.id, if (picked) "picked/$kind" else kind).apply { mkdirs() }; val to = File(folder, Titles.key(game.file) + ".png"); val next = File(to.path + ".new")
        next.writeBytes(bytes)
        return if (next.renameTo(to)) Uri.fromFile(to) else null
    }

    /** What was read about a system's games elsewhere: its story and its facts, by the game's file. */
    fun told(context: Context, system: String): Map<String, Pair<String, String>> = synchronized(this) {
        runCatching { JSONObject(File(context.filesDir, "art/$system/about.json").readText()).let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { it.optString("d") to it.optString("i") } } } }.getOrDefault(emptyMap())
    }
    fun tell(context: Context, game: Game, about: String, facts: String) = synchronized(this) {
        val f = File(context.filesDir, "art/${game.system.id}/about.json").apply { parentFile!!.mkdirs() }
        val o = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
        o.put(Titles.key(game.file), JSONObject().put("d", about).put("i", facts))
        val next = File(f.path + ".new"); next.writeText(o.toString()); next.renameTo(f)
    }

    /** A cover from elsewhere, for a game that has none. */
    fun put(context: Context, game: Game, bytes: ByteArray) {
        val to = File(dir(context, game.system.id, "covers").apply { mkdirs() }, Titles.key(game.file) + ".png")
        if (to.isFile || BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }.outWidth <= 0) return
        val next = File(to.path + ".new"); next.writeBytes(bytes); next.renameTo(to)
    }

    fun missing(library: List<Game>) = library.filter { it.art["covers"] == null && it.system.id in Names.libretro }

    /**
     * Fetches what it can, and gives back the library with it. Slow: never on
     * the main thread. [tell] hears done, all and found; [stop] ends it early
     * with what there is.
     */
    fun fetch(context: Context, library: List<Game>, tell: (String, Int, Int, Int) -> Unit, stop: () -> Boolean): Pair<List<Game>, Int> {
        val want = missing(library); var done = 0; var found = 0
        val new = HashMap<String, Map<String, Uri>>()
        for ((system, games) in want.groupBy { it.system }) {
            if (stop()) break
            tell(system.name, done, want.size, found)
            val name = Names.libretro.getValue(system.id)
            // One list a system, then only pictures that are sure to be there.
            val list = runCatching {
                val o = JSONObject(Store.bytes("https://api.github.com/repos/libretro-thumbnails/${name.replace(' ', '_')}/git/trees/master:Named_Boxarts", 24 shl 20).toString(Charsets.UTF_8)).getJSONArray("tree")
                Names.Covers((0 until o.length()).map { o.getJSONObject(it).getString("path") }.filter { it.endsWith(".png") })
            }.getOrElse { if (it is java.net.UnknownHostException) throw it; null }
            for (g in games) {
                if (stop()) break
                val file = list?.of(g.file)
                if (file != null) {
                    val got = HashMap<String, Uri>()
                    for ((kind, folder) in kinds) {
                        if (g.art[kind] != null) continue
                        val to = File(dir(context, system.id, kind).apply { mkdirs() }, Titles.key(g.file) + ".png")
                        val ok = to.isFile || runCatching {
                            val b = Store.bytes("https://thumbnails.libretro.com/${Uri.encode(name)}/$folder/${Uri.encode(file)}", 12 shl 20)
                            check(BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }.outWidth > 0)
                            val next = File(to.path + ".new"); next.writeBytes(b); check(next.renameTo(to))
                        }.isSuccess
                        if (ok) got[kind] = Uri.fromFile(to) else if (kind == "covers") break
                    }
                    if (got.isNotEmpty()) { new[g.id] = got; found++ }
                }
                done++; tell(system.name, done, want.size, found)
            }
        }
        return library.map { g -> new[g.id]?.let { Game(g.system, g.file, g.rom, g.path, it + g.art, g.about, g.facts, g.size) } ?: g } to found
    }
}
