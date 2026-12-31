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
    private fun dir(context: Context, system: String, kind: String) = File(root(context), "$system/$kind")

    // ---- Where it lies ------------------------------------------------------------

    /** In the app it goes when the app goes. In a folder of its own it can move with the card, or be synced. */
    private fun inside(c: Context) = File(c.filesDir, "art")
    private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
    /** The folder the player chose for it, or null for the app itself. */
    fun home(c: Context): File? = prefs(c).getString("art home", null)?.let(::File)
    private fun root(c: Context): File = home(c)?.takeIf { SyncEngine.allowed(c) && (it.isDirectory || it.mkdirs()) } ?: inside(c)
    /** The storages a folder can be on, with their names. */
    fun places(c: Context): List<Pair<String, File>> = c.getExternalFilesDirs(null).filterNotNull().mapNotNull { d -> d.path.substringBefore("/Android/", "").takeIf { it.isNotEmpty() } }.distinct()
        .mapIndexed { n, p -> (if (n == 0) "Device storage" else "Memory card") to File(p, "FITA/artwork") }
    /** How many pictures are in it. */
    fun count(folder: File) = folder.walkTopDown().count { it.extension == "png" }

    /**
     * Takes all of it to [to], or into the app for null. What is there already stays and is used.
     * Only when everything has arrived the app's own is emptied; a folder outside is left as it is.
     * Not on the main thread. [tell] hears done and all.
     */
    fun move(c: Context, to: File?, tell: (Int, Int) -> Unit) = synchronized(this) {
        val goal = to ?: inside(c)
        // The app can have some of its own beside the folder, from when that wasn't there.
        val from = listOf(root(c), inside(c)).distinctBy { it.canonicalPath }.filter { it.canonicalPath != goal.canonicalPath && it.isDirectory }
        check(goal.isDirectory || goal.mkdirs()) { "FITA can't make its folder there." }
        // Else every cover would turn up among the player's photos.
        if (to != null) File(to, ".nomedia").createNewFile()
        val all = from.flatMap { r -> r.walkTopDown().filter { it.isFile && it.name != ".nomedia" && !it.name.endsWith(".new") }.map { it to File(goal, it.relativeTo(r).path) } }
        check(goal.usableSpace > all.sumOf { it.first.length() } + (50L shl 20)) { "There isn't enough room there." }
        for ((n, pair) in all.withIndex()) {
            val (f, at) = pair; if (n % 20 == 0) tell(n, all.size)
            at.parentFile!!.mkdirs()
            if (f.extension == "json") join(f, at)
            else if (!at.isFile) { val part = File(at.path + ".new"); f.copyTo(part, overwrite = true); check(part.length() == f.length() && part.renameTo(at)) { "A picture couldn't be copied. Nothing was changed." } }
        }
        prefs(c).edit().apply { if (to == null) remove("art home") else putString("art home", to.path) }.commit()
        if (to != null) inside(c).deleteRecursively()
    }
    /** What both know about games, together. What was there goes before. */
    private fun join(f: File, at: File) {
        val new = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        runCatching { JSONObject(at.readText()) }.getOrNull()?.let { old -> for (k in old.keys()) new.put(k, old.get(k)) }
        write(at, new)
    }
    private fun write(f: File, o: JSONObject) { f.parentFile!!.mkdirs(); val next = File(f.path + ".new"); next.writeText(o.toString()); check(next.renameTo(f)) { "FITA can't write there." } }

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
    private fun ids(context: Context): JSONObject {
        val f = File(root(context), "picked.json"); val o = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
        // They used to be in the app's settings.
        val old = context.getSharedPreferences("picked", Context.MODE_PRIVATE)
        if (old.all.isNotEmpty()) { for ((k, v) in old.all) if (!o.has(k)) o.put(k, "$v"); if (runCatching { write(f, o) }.isSuccess) old.edit().clear().apply() }
        return o
    }
    fun pickedId(context: Context, game: Game): String? = synchronized(this) { ids(context).optString(game.key).ifEmpty { null } }
    fun pickId(context: Context, game: Game, id: String) { synchronized(this) { runCatching { write(File(root(context), "picked.json"), ids(context).put(game.key, id)) } }; manual(context, game).delete() }
    fun unpickAll(context: Context, game: Game) { unpick(context, game); synchronized(this) { runCatching { write(File(root(context), "picked.json"), ids(context).apply { remove(game.key) }) } }; manual(context, game).delete() }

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
        runCatching { JSONObject(File(root(context), "$system/about.json").readText()).let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { it.optString("d") to it.optString("i") } } } }.getOrDefault(emptyMap())
    }
    fun tell(context: Context, game: Game, about: String, facts: String) = synchronized(this) {
        val f = File(root(context), "${game.system.id}/about.json").apply { parentFile!!.mkdirs() }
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
        return library.map { g -> new[g.id]?.let { g.with(art = it + g.art) } ?: g } to found
    }
}
