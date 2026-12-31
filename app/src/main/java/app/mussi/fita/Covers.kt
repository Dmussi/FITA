package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.mussi.fita.core.Names
import app.mussi.fita.core.Titles
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Covers and screenshots for games that have none, from the libretro
 * project's collection and the LaunchBox Games Database. No account needed. The player's own artwork always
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
    fun count(folder: File) = folder.walkTopDown().count { it.extension in setOf("png", "jpg", "jpeg", "webp") }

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

    /** The copy of the player's own artwork, beside what FITA fetched, so each keeps its turn. */
    private const val YOURS = "yours"
    fun yours(context: Context, system: String): Map<String, Map<String, Uri>> = (Library.ART + "manuals").associateWith { kind ->
        dir(context, system, "$YOURS/$kind").listFiles().orEmpty().filter { !it.name.endsWith(".new") }.associate { Titles.key(it.name) to Uri.fromFile(it) }
    }.filterValues { it.isNotEmpty() }
    /** True for what FITA fetched itself, and may fetch again. */
    fun fetched(uri: Uri) = uri.scheme == "file" && "/$YOURS/" !in uri.path.orEmpty()

    /**
     * Copies the player's ES-DE artwork for [library] into FITA's folder. Theirs stays where it is.
     * What was copied before is skipped, so it can be done again after new artwork came.
     * Not on the main thread. Gives back how many are there, and how many couldn't be read.
     */
    fun bring(c: Context, media: Uri, library: List<Game>, tell: (Int, Int) -> Unit, stop: () -> Boolean): Pair<Int, Int> {
        val goal = checkNotNull(home(c)?.takeIf { it == root(c) }) { "FITA's artwork folder isn't here now." }
        val all = runCatching { Library.yours(c, media, library) }.getOrElse { error("Your ES-DE folder can't be read. Choose it again.") }
        check(all.isNotEmpty()) { "There is no ES-DE artwork for your games in that folder." }
        val want = all.map { it to File(goal, "${it.system}/$YOURS/${it.kind}/${Titles.key(it.name)}.${it.name.substringAfterLast('.').lowercase()}") }
            .filterNot { (p, at) -> at.isFile && p.size > 0 && at.length() == p.size }
        check(goal.usableSpace > want.sumOf { maxOf(0, it.first.size) } + (50L shl 20)) { "There isn't enough room there for your ES-DE artwork." }
        var lost = 0; var done = 0
        for ((p, at) in want) {
            if (stop()) break
            if (done % 20 == 0) tell(done, want.size)
            val part = File(at.path + ".new")
            val ok = runCatching {
                at.parentFile!!.mkdirs()
                checkNotNull(c.contentResolver.openInputStream(p.uri)).use { i -> part.outputStream().use { i.copyTo(it) } }
                check(part.length() > 0 && (p.size <= 0 || part.length() == p.size))
                // The same picture as another kind of file, from before.
                at.parentFile!!.listFiles { f -> f != at && f != part && Titles.key(f.name) == Titles.key(at.name) }?.forEach { it.delete() }
                check(part.renameTo(at))
            }.isSuccess
            if (!ok) { part.delete(); lost++ }
            done++
        }
        // ES-DE's descriptions are in its game lists: they go along, where FITA has none of its own.
        synchronized(this) {
            for ((system, games) in library.filter { it.about.isNotEmpty() || it.facts.isNotEmpty() }.groupBy { it.system.id }) runCatching {
                val f = File(goal, "$system/about.json"); val o = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
                for (g in games) Titles.key(g.file).let { if (!o.has(it)) o.put(it, JSONObject().put("d", g.about).put("i", g.facts)) }
                write(f, o)
            }
        }
        return all.size - (want.size - done) - lost to lost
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

    fun missing(library: List<Game>) = library.filter { it.art["covers"] == null }
    /** Those with a front, and no picture for another side. */
    fun half(library: List<Game>) = library.filter { it.art["covers"] != null && (it.art["backcovers"] == null || it.art["spines"] == null) }

    /** Where tools/boxes puts its lists, and where the pictures in them are. */
    private const val LISTS = "https://raw.githubusercontent.com/Dmussi/FITA/boxes/"
    private const val BOXES = "https://images.launchbox-app.com/"

    /** Scans can be far bigger than any screen here: as large as a box is ever seen, and no more. Null when it's no picture. */
    private fun fit(b: ByteArray): ByteArray? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o)
        val big = maxOf(o.outWidth, o.outHeight); if (big <= 0) return null
        if (big <= MOST && b.size < 500_000) return b
        var n = 1; while (big / (n * 2) >= MOST) n *= 2
        val p = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = n }) ?: return null
        val by = minOf(1f, MOST / maxOf(p.width, p.height).toFloat())
        val small = if (by < 1f) Bitmap.createScaledBitmap(p, maxOf(1, (p.width * by).toInt()), maxOf(1, (p.height * by).toInt()), true) else p
        @Suppress("DEPRECATION") return ByteArrayOutputStream().also { small.compress(if (small.hasAlpha()) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray().also { if (small !== p) small.recycle(); p.recycle() }
    }
    private const val MOST = 1200

    /**
     * Fetches what it can for [want], and gives back the library with it: fronts from the libretro
     * project, then what is still missing of a box from LaunchBox's. Slow: never on the main thread.
     * [tell] hears done, all and found; [stop] ends it early with what there is.
     */
    fun fetch(context: Context, library: List<Game>, want: List<Game>, tell: (String, Int, Int, Int) -> Unit, stop: () -> Boolean): Pair<List<Game>, Int> {
        var done = 0; var found = 0; var heard = false; var deaf: Throwable? = null
        val new = HashMap<String, Map<String, Uri>>()
        fun <T> hear(ask: () -> T): T? = runCatching(ask).onSuccess { heard = true }.onFailure { if (it is java.io.IOException) deaf = it }.getOrNull()
        fun keep(g: Game, kind: String, bytes: ByteArray): Uri {
            val to = File(dir(context, g.system.id, kind).apply { mkdirs() }, Titles.key(g.file) + ".png"); val next = File(to.path + ".new")
            next.writeBytes(bytes); check(next.renameTo(to)); return Uri.fromFile(to)
        }
        fun mine(g: Game, kind: String) = File(dir(context, g.system.id, kind), Titles.key(g.file) + ".png").takeIf { it.isFile }?.let(Uri::fromFile)
        for ((system, games) in want.groupBy { it.system }) {
            if (stop()) break
            tell(system.name, done, want.size, found)
            val name = Names.libretro[system.id]
            // One list a system, then only pictures that are sure to be there.
            val list = if (name == null || games.all { it.art["covers"] != null }) null else hear {
                val o = JSONObject(Store.bytes("https://api.github.com/repos/libretro-thumbnails/${name.replace(' ', '_')}/git/trees/master:Named_Boxarts", 24 shl 20).toString(Charsets.UTF_8)).getJSONArray("tree")
                Names.Covers((0 until o.length()).map { o.getJSONObject(it).getString("path") }.filter { it.endsWith(".png") })
            }
            val boxes = hear { Names.Boxes(Store.bytes("$LISTS${system.id}.tsv", 8 shl 20).toString(Charsets.UTF_8).lines()) }
            // Without any answer at all there is no internet.
            if (!heard) deaf?.let { throw it }
            for (g in games) {
                if (stop()) break
                val got = HashMap<String, Uri>()
                val file = if (g.art["covers"] == null) list?.of(g.file) else null
                if (file != null) for ((kind, folder) in kinds) {
                    if (g.art[kind] != null) continue
                    val at = mine(g, kind) ?: runCatching { keep(g, kind, checkNotNull(fit(Store.bytes("https://thumbnails.libretro.com/${Uri.encode(name)}/$folder/${Uri.encode(file)}", 12 shl 20)))) }.getOrNull()
                    if (at != null) got[kind] = at else if (kind == "covers") break
                }
                for ((kind, picture) in boxes?.of(g.file).orEmpty()) {
                    if (stop()) break
                    if (g.art[kind] != null || kind in got) continue
                    (mine(g, kind) ?: runCatching { keep(g, kind, checkNotNull(fit(Store.bytes(BOXES + Uri.encode(picture), 24 shl 20)))) }.getOrNull())?.let { got[kind] = it }
                }
                if (got.isNotEmpty()) { new[g.id] = got; found++ }
                done++; tell(system.name, done, want.size, found)
            }
        }
        return library.map { g -> new[g.id]?.let { g.with(art = it + g.art) } ?: g } to found
    }
}
