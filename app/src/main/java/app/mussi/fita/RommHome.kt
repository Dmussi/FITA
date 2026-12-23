package app.mussi.fita

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import app.mussi.fita.core.RommNames
import app.mussi.fita.core.SaveNames
import app.mussi.fita.core.Systems
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Where FITA is signed in, and the games on their way from there to the shelf. */
object RommHome {
    private fun prefs(c: Context) = c.getSharedPreferences("romm", Context.MODE_PRIVATE)
    /** Which ROM there each game here came from. */
    private fun games(c: Context) = c.getSharedPreferences("romm-games", Context.MODE_PRIVATE)
    private var made: Romm? = null

    fun on(c: Context) = prefs(c).contains("key")
    fun host(c: Context) = prefs(c).getString("base", "")!!.substringAfter("//")
    /** RomM lets this device keep saves there. */
    fun may(c: Context) = on(c) && prefs(c).getBoolean("may", false)
    fun savesOn(c: Context) = may(c) && prefs(c).getBoolean("saves", false)
    fun saves(c: Context, on: Boolean) = prefs(c).edit().putBoolean("saves", on).apply()
    fun saves(c: Context): Cloud? = if (savesOn(c)) romm(c) else null

    fun device(c: Context): String = prefs(c).getString("device", null) ?: UUID.randomUUID().toString().also { prefs(c).edit().putString("device", it).apply() }

    @Synchronized fun romm(c: Context): Romm? = made ?: prefs(c).getString("key", null)?.let { key ->
        val all = games(c.applicationContext)
        Romm(prefs(c).getString("base", "")!!, key) { system, stem -> all.getInt("$system/${stem.lowercase()}", 0).takeIf { it > 0 } }.also { made = it }
    }
    @Synchronized fun enter(c: Context, base: String, pass: Romm.Pass) {
        // Another server numbers its games its own way.
        if (prefs(c).getString("last", null) != base) games(c).edit().clear().apply()
        prefs(c).edit().putString("base", base).putString("last", base).putString("key", pass.key).putInt("id", pass.id).putBoolean("may", pass.saves).apply(); made = null
    }
    /** Off the main thread. */
    fun leave(c: Context) {
        val r = romm(c); val id = prefs(c).getInt("id", 0)
        synchronized(this) { prefs(c).edit().remove("key").remove("id").remove("may").remove("saves").apply(); made = null }
        r?.leave(id)
    }

    // ---- Downloads -------------------------------------------------------------------

    class State(val says: String, val part: Float, val busy: Boolean, val bad: Boolean = false)
    private val states = ConcurrentHashMap<Int, State>()
    private val stopped = ConcurrentHashMap.newKeySet<Int>()
    private val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Both on the main thread. */
    var onChange: (() -> Unit)? = null
    var arrived: ((List<Game>) -> Unit)? = null

    fun state(rom: Romm.Rom): State? = states[rom.id]
    val busy get() = states.values.count { it.busy }
    private fun say(rom: Romm.Rom, s: State?) { if (s == null) states.remove(rom.id) else states[rom.id] = s; main.post { onChange?.invoke() } }
    fun stop(rom: Romm.Rom) { if (states[rom.id]?.busy == true) stopped += rom.id }

    fun get(context: Context, roms: Uri, rom: Romm.Rom) {
        if (states[rom.id]?.busy == true) return
        val c = context.applicationContext; val r = romm(c) ?: return
        stopped -= rom.id; say(rom, State("Waiting for its turn…", -1f, true))
        queue.execute {
            val end = runCatching { bring(c, r, roms, rom) }
            end.onSuccess { list ->
                if (list == null) { say(rom, null); return@execute }
                games(c).edit().apply { for (g in list) putInt("${g.system.id}/${SaveNames.stem(g.file).lowercase()}", rom.id) }.apply()
                main.post { val to = arrived; if (to != null) to(list) else queue.execute { Library.keep(c, Library.with(Library.kept(c), list)) } }
                say(rom, State("On your shelf", 1f, false))
            }.onFailure { say(rom, State((it as? Romm.Sorry)?.message ?: (it as? IllegalStateException)?.message ?: "The game can't be written to your ROM folder.", 0f, false, bad = true)) }
        }
    }

    /** Null: stopped. */
    private fun bring(c: Context, r: Romm, roms: Uri, rom: Romm.Rom): List<Game>? {
        fun stop() = rom.id in stopped
        if (stop()) return null
        say(rom, State("Asking RomM…", -1f, true))
        val parts: List<Romm.Part?> = if (rom.many) r.parts(rom) else listOf(null)
        if (parts.none { Systems.accepts(rom.system, it?.name ?: rom.file) }) throw Romm.Sorry("FITA can't play the files of this game.")
        var folder = Library.home(c, roms, rom.system)
        if (rom.many) folder = Library.folder(c, roms, folder, RommNames.safe(rom.file))
        val whole = if (rom.many) parts.sumOf { it!!.size } else rom.size
        var before = 0L; var told = 0L; val games = ArrayList<Game>()
        for (p in parts) {
            val name = RommNames.safe(p?.name ?: rom.file); val size = p?.size ?: rom.size
            val there = Library.find(c, roms, folder, name)
            val id = if (there != null) {
                // Never written over: it may be another version of the game.
                if (size > 0 && there.second != size) throw Romm.Sorry("Another file called $name is already in that folder.")
                there.first
            } else {
                val half = "$name.fita-part"; val resolver = c.contentResolver
                Library.find(c, roms, folder, half)?.let { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(roms, it.first)) }
                val doc = DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(roms, folder), "application/octet-stream", half) ?: throw Romm.Sorry("The game can't be written to your ROM folder.")
                var ok = false
                try {
                    val out = resolver.openOutputStream(doc, "w") ?: throw Romm.Sorry("The game can't be written to your ROM folder.")
                    ok = out.use { o -> r.download(rom, p, o, { n ->
                        val now = System.currentTimeMillis()
                        if (now - told > 250) { told = now; val all = before + n; say(rom, State("${SaveNames.size(all)} of ${SaveNames.size(whole)}", if (whole > 0) (all.toFloat() / whole).coerceIn(0f, 1f) else -1f, true)) }
                    }, ::stop) }
                    if (ok) DocumentsContract.renameDocument(resolver, doc, name)
                } catch (x: Throwable) { ok = false; throw x } finally { if (!ok) runCatching { DocumentsContract.deleteDocument(resolver, doc) } }
                if (!ok) return null
                Library.find(c, roms, folder, name)?.first ?: throw Romm.Sorry("The game can't be given its name in your ROM folder.")
            }
            before += size
            if (Systems.accepts(rom.system, name)) games += Game(rom.system, name, DocumentsContract.buildDocumentUriUsingTree(roms, id), Library.pathOf(roms, id), emptyMap(), rom.about)
        }
        // Its cover is worth having, not worth failing for.
        val picture = if (rom.picture.isBlank()) null else runCatching { r.picture(rom.picture) }.getOrNull()
        return games.map { g ->
            if (picture != null) runCatching { Covers.put(c, g, picture) }
            val key = app.mussi.fita.core.Titles.key(g.file)
            Game(g.system, g.file, g.rom, g.path, Covers.mine(c, g.system.id).mapNotNull { (kind, all) -> all[key]?.let { kind to it } }.toMap(), g.about)
        }
    }
}
