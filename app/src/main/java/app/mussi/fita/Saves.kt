package app.mussi.fita

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.mussi.fita.core.Exchange
import app.mussi.fita.core.SaveNames
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Looks after the saves your emulators write. FITA doesn't move them about:
 * it copies them into its own storage before and after a game, and changes one
 * only when the player says so, with the one that was there copied first.
 */
class Saves(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("saves", Context.MODE_PRIVATE)
    private val root = File(this.context.filesDir, "saves")

    // ---- The folders ---------------------------------------------------------

    val folders: List<Uri> get() = runCatching { JSONArray(prefs.getString("folders", "[]")).let { a -> List(a.length()) { Uri.parse(a.getString(it)) } } }.getOrDefault(emptyList())
    private fun folders(all: List<Uri>) = prefs.edit().putString("folders", JSONArray(all.map { it.toString() }).toString()).apply()
    fun add(tree: Uri) = folders((folders + tree).distinct())
    fun drop(tree: Uri) { folders(folders - tree); runCatching { context.contentResolver.releasePersistableUriPermission(tree, RIGHTS) } }
    fun name(tree: Uri) = runCatching { DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifEmpty { "All storage" } }.getOrDefault("?")

    /** A save as it lies in its folder. */
    class Found(val tree: Uri, val parent: String, val doc: Uri, val name: String, val size: Long, val time: Long)

    private fun look(tree: Uri, dir: String, game: Game, deep: Int, into: MutableList<Found>) {
        val c = DocumentsContract.Document.COLUMN_DOCUMENT_ID; val dirs = ArrayList<String>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir), arrayOf(c, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { q ->
            while (q.moveToNext()) {
                val id = q.getString(0) ?: continue; val name = q.getString(1) ?: continue
                if (q.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) { if (!name.startsWith(".")) dirs += id }
                else if (SaveNames.ofGame(name, game.file, game.system.extensions) && q.getLong(3) in 1..BIG) into += Found(tree, dir, DocumentsContract.buildDocumentUriUsingTree(tree, id), name, q.getLong(3), q.getLong(4))
            }
        } ?: error("The save folder ${name(tree)} can't be read. Choose it again.")
        // Folders by system or core, and by system within a core.
        if (deep > 0) for (d in dirs.take(80)) look(tree, d, game, deep - 1, into)
    }

    /** A game's saves, in every folder. Slow on a big card. */
    fun of(game: Game): List<Found> = ArrayList<Found>().also { all -> for (t in folders) look(t, DocumentsContract.getTreeDocumentId(t), game, 2, all) }.distinctBy { it.doc }.also { all ->
        // Where this system's saves lie: one that comes from elsewhere goes there too.
        for (f in all) if (SaveNames.conflict(f.name) == null) prefs.edit().putString(homeOf(game, f.name), JSONArray().put(f.tree.toString()).put(f.parent).toString()).apply()
    }
    private fun homeOf(game: Game, name: String) = "home:${game.system.id}:${if (Exchange.state(name)) "state" else name.substringAfterLast('.').lowercase()}"

    private fun read(doc: Uri) = context.contentResolver.openInputStream(doc)?.use { it.readBytes() } ?: error("A save can't be read.")
    private fun print(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    // ---- Copies --------------------------------------------------------------

    class Kept(val name: String, val file: File, val print: String, val tree: Uri, val parent: String, val time: Long)
    class Copy(val time: Long, val files: List<Kept>) { val size get() = files.sumOf { it.file.length() } }

    private fun dir(game: Game) = File(root, MessageDigest.getInstance("SHA-256").digest(game.key.toByteArray()).take(12).joinToString("") { "%02x".format(it) })

    fun copies(game: Game): List<Copy> = dir(game).listFiles { f -> f.isDirectory && f.name.all(Char::isDigit) }.orEmpty().mapNotNull { d ->
        runCatching {
            val a = JSONArray(File(d, "list.json").readText())
            Copy(d.name.toLong(), List(a.length()) { a.getJSONObject(it) }.mapIndexed { i, o -> Kept(o.getString("name"), File(d, "$i"), o.getString("print"), Uri.parse(o.getString("tree")), o.getString("parent"), o.optLong("time")) })
        }.getOrNull()
    }.sortedByDescending { it.time }

    /** Copies the saves as they are now. True when they differ from the last copy. */
    fun copy(game: Game, found: List<Found> = of(game)): Boolean {
        if (found.isEmpty()) return false
        val bytes = found.map { it to read(it.doc) }
        val now = bytes.map { it.first.name to print(it.second) }.sortedBy { it.first + it.second }
        val before = copies(game)
        if (before.firstOrNull()?.files?.map { it.name to it.print }?.sortedBy { it.first + it.second } == now) return false
        store(game, bytes.map { (f, b) -> Piece(f.name, b, f.tree, f.parent, f.time) })
        return true
    }

    private class Piece(val name: String, val bytes: ByteArray, val tree: Uri, val parent: String, val time: Long)

    private fun store(game: Game, all: List<Piece>) {
        val times = copies(game).map { it.time }
        // A number of its own, also twice in one moment.
        val time = maxOf(System.currentTimeMillis(), (times.maxOrNull() ?: 0) + 1)
        val next = File(dir(game), "new").apply { deleteRecursively(); check(mkdirs()) { "There is no room to copy the saves." } }
        val list = JSONArray()
        for ((i, p) in all.withIndex()) {
            java.io.FileOutputStream(File(next, "$i")).use { it.write(p.bytes); it.fd.sync() }
            list.put(JSONObject().put("name", p.name).put("print", print(p.bytes)).put("tree", p.tree.toString()).put("parent", p.parent).put("time", p.time))
        }
        File(next, "list.json").writeText(list.toString())
        // Only whole copies get a number.
        check(next.renameTo(File(dir(game), "$time"))) { "The saves couldn't be copied." }
        for (t in SaveNames.old(times + time, KEEP)) File(dir(game), "$t").deleteRecursively()
    }

    /** Puts bytes where a save belongs, and reads them back to be sure. */
    private fun write(tree: Uri, parent: String, name: String, bytes: ByteArray) {
        val r = context.contentResolver
        fun there(): Uri? = r.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { q -> var u: Uri? = null; while (q.moveToNext()) if (q.getString(1) == name) u = DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0)); u }
        val doc = there() ?: DocumentsContract.createDocument(r, DocumentsContract.buildDocumentUriUsingTree(tree, parent), "application/octet-stream", name) ?: error("$name couldn't be made.")
        (r.openOutputStream(doc, "wt") ?: error("$name can't be written.")).use { it.write(bytes) }
        check(print(read(doc)) == print(bytes)) { "$name wasn't written whole. Its copy is safe in FITA." }
    }

    /** Puts an old copy back. The saves there now are copied first. */
    fun restore(game: Game, copy: Copy) {
        // Read whole before anything else: the new copy may push this one out.
        val old = copy.files.filter { SaveNames.conflict(it.name) == null }.map { k -> k to k.file.readBytes().also { check(print(it) == k.print) { "This copy is damaged, so nothing was changed." } } }
        copy(game)
        for ((k, bytes) in old) write(k.tree, k.parent, k.name, bytes)
    }

    // ---- Two devices changed the same save --------------------------------------

    /** [keep]: true for the other one. Off the main thread. Both are in FITA's copies before anything changes. */
    class Clash(val name: String, val ourTime: Long, val ourSize: Long, val time: Long, val size: Long, val where: String, val keep: (Boolean) -> Unit)

    fun clashes(game: Game, found: List<Found>): List<Clash> = found.mapNotNull { f ->
        val c = SaveNames.conflict(f.name) ?: return@mapNotNull null
        val ours = found.firstOrNull { it.name == c.original && it.parent == f.parent && it.tree == f.tree } ?: return@mapNotNull null
        Clash(ours.name, ours.time, ours.size, f.time, f.size, "From Syncthing") { other ->
            copy(game)
            val now = copies(game).firstOrNull()?.files.orEmpty().map { it.name }
            check(ours.name in now && f.name in now) { "The saves couldn't be copied, so nothing was changed." }
            if (other) write(ours.tree, ours.parent, ours.name, read(f.doc))
            DocumentsContract.deleteDocument(context.contentResolver, f.doc)
        }
    }

    // ---- The cloud ------------------------------------------------------------------

    private val marks = this.context.getSharedPreferences("saves-exchanged", Context.MODE_PRIVATE)
    private val google get() = Drive.App(context.getString(R.string.drive_id), context.getString(R.string.drive_secret))
    /** This build knows its name at Google. */
    val driveReady get() = google.id.isNotBlank()
    val driveOn get() = prefs.contains("drive")
    private var made: Drive? = null
    @Synchronized fun drive(): Drive = made ?: Drive(google, keep = { r -> prefs.edit().apply { if (r == null) remove("drive") else putString("drive", r) }.apply() }, refresh = prefs.getString("drive", null)).also { made = it }
    fun driveOff() { drive().leave(); marks.edit().clear().apply() }
    /** RomM when the player chose it, else Drive: one place, so nobody has to ask which is right. */
    private fun cloud(): Cloud? = RommHome.saves(context) ?: if (driveReady && driveOn) drive() else null
    fun forget(cloud: String) = marks.edit().apply { for (k in marks.all.keys) if (k.startsWith("$cloud:")) remove(k) }.apply()

    private fun mark(c: Cloud, game: Game, name: String) = "${c.name}:${game.system.id}/${name.lowercase()}"
    private val by get() = android.os.Build.MODEL ?: "Android"
    /** This device's save of each name: the one written last, should there be two. */
    private fun ours(found: List<Found>) = found.filter { Exchange.travels(it.name, states) }.sortedByDescending { it.time }.distinctBy { it.name.lowercase() }

    /** Brings in what is newer there. Gives back what only the player can decide. */
    private fun fetch(c: Cloud, game: Game, found: List<Found>, skip: () -> Boolean): List<Clash> {
        // On a thread of its own, so nobody has to wait for a slow answer.
        val stem = SaveNames.stem(game.file); val mine = ours(found)
        class Here(val f: Found, val print: String)
        val here = mine.associate { it.name.lowercase() to Here(it, c.print(read(it.doc))) }
        val job = java.util.concurrent.FutureTask {
            c.list(game.system.id, stem).filter { SaveNames.ofGame(it.name, game.file, game.system.extensions) && Exchange.travels(it.name, states) }.mapNotNull { i ->
                val h = here[i.name.lowercase()]
                when (Exchange.decide(h?.print, i.print, marks.getString(mark(c, game, i.name), null))) {
                    Exchange.Do.NOTHING -> { marks.edit().putString(mark(c, game, i.name), i.print).apply(); null }
                    Exchange.Do.SEND -> null
                    Exchange.Do.FETCH -> Triple(i, c.get(i), false)
                    Exchange.Do.ASK -> Triple(i, c.get(i), true)
                }
            }
        }
        kotlin.concurrent.thread(isDaemon = true, name = "fita-cloud") { job.run() }
        val end = System.currentTimeMillis() + 15_000
        while (!job.isDone) { if (skip()) return emptyList(); if (System.currentTimeMillis() > end) error("${c.name} is slow. You're playing with the save you have."); Thread.sleep(40) }
        val got = try { job.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        if (skip()) return emptyList()
        val asks = ArrayList<Clash>()
        for ((i, bytes, ask) in got) {
            val h = here[i.name.lowercase()]?.f; val print = c.print(bytes)
            fun done(p: String) = marks.edit().putString(mark(c, game, i.name), p).apply()
            if (!ask) {
                // What is here was copied by whoever called this.
                val (tree, parent) = h?.let { it.tree to it.parent } ?: place(game, i) ?: continue
                write(tree, parent, h?.name ?: i.name, bytes); done(print)
            } else asks += Clash(h!!.name, h.time, h.size, i.time, i.size, "${c.name}${if (i.by.isBlank()) "" else ", ${i.by}"}") { other ->
                copy(game)
                if (other) { write(h.tree, h.parent, h.name, bytes); done(print) }
                else {
                    store(game, listOf(Piece(h.name, bytes, h.tree, h.parent, i.time)))
                    val b = read(h.doc); c.put(game.system.id, stem, h.name, b, i, by, way(game, h)); done(c.print(b))
                }
            }
        }
        return asks
    }

    /** Save states go along too. Off by itself: they only load in the same emulator. */
    var states: Boolean get() = prefs.getBoolean("states", false); set(on) = prefs.edit().putBoolean("states", on).apply()

    /** The ROM's own folder, as RetroArch calls the one it sorts saves into. */
    private fun rom(game: Game) = (game.path ?: runCatching { DocumentsContract.getDocumentId(game.rom) }.getOrDefault("")).trimEnd('/').substringBeforeLast('/', "").substringAfterLast('/').substringAfterLast(':')
    private fun core(game: Game) = Emulators.chosen(context, game.system.id)?.core?.let(app.mussi.fita.core.Mirror::folder)
    private fun way(game: Game, f: Found): String {
        val dir = f.parent.substringAfterLast('/').substringAfterLast(':')
        return if (f.parent == DocumentsContract.getTreeDocumentId(f.tree)) "" else if (dir.equals(rom(game), true)) SaveNames.ROM else if (dir.equals(core(game), true)) SaveNames.CORE else ""
    }

    private fun inside(tree: Uri, dir: String): Map<String, String> = LinkedHashMap<String, String>().also { all ->
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)
            ?.use { q -> while (q.moveToNext()) if (q.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR && !q.getString(1).startsWith(".")) all[q.getString(1)] = q.getString(0) }
    }

    /** Where a save goes that this device never had. Null: there is no folder for its kind. */
    private fun place(game: Game, i: Cloud.Item): Pair<Uri, String>? {
        val state = Exchange.state(i.name); val word = if (state) "states" else "saves"
        fun isState(t: Uri) = name(t).substringAfterLast('/').contains("state", true)
        // A folder of its kind, or one that holds both.
        var t = folders.firstOrNull { isState(it) == state }; var dir = t?.let(DocumentsContract::getTreeDocumentId)
        for (x in folders) { val root = DocumentsContract.getTreeDocumentId(x); val own = inside(x, root).entries.firstOrNull { it.key.equals(word, true) }?.value; if (own != null) { t = x; dir = own; break } }
        val tree = t ?: return null; val base = dir ?: return null
        val there = inside(tree, base)
        val sub = SaveNames.place(there.keys.toList(), rom(game), core(game), app.mussi.fita.core.Systems.all.flatMapTo(HashSet()) { it.folders }, app.mussi.fita.core.Mirror.coreFolders, i.way)
        if (sub == null) return prefs.getString(homeOf(game, i.name), null)?.let { s -> runCatching { JSONArray(s).let { Uri.parse(it.getString(0)) to it.getString(1) } }.getOrNull() }?.takeIf { it.first in folders } ?: (tree to base)
        there[sub]?.let { return tree to it }
        val made = DocumentsContract.createDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, base), DocumentsContract.Document.MIME_TYPE_DIR, sub) ?: error("The folder $sub couldn't be made.")
        return tree to DocumentsContract.getDocumentId(made)
    }

    /** After a game: what changed here goes there. Null: nothing did. On a thread of its own. */
    fun push(game: Game): String? {
        val c = cloud() ?: return null
        return runCatching {
            val stem = SaveNames.stem(game.file); if (!c.knows(game.system.id, stem)) return null
            val there = c.list(game.system.id, stem).associateBy { it.name.lowercase() }; var sent = 0; var both = false
            for (f in ours(of(game))) {
                val b = read(f.doc); val p = c.print(b); val i = there[f.name.lowercase()]; val m = mark(c, game, f.name)
                when (Exchange.decide(p, i?.print, marks.getString(m, null))) {
                    Exchange.Do.SEND -> { c.put(game.system.id, stem, f.name, b, i, by, way(game, f)); marks.edit().putString(m, p).apply(); sent++ }
                    Exchange.Do.NOTHING -> marks.edit().putString(m, p).apply()
                    // Changed there while you played: you choose when you play it next.
                    Exchange.Do.ASK -> both = true
                    Exchange.Do.FETCH -> {}
                }
            }
            if (both) "${c.name} has another save of this game. FITA asks you next time." else if (sent > 0) "Your save is in ${c.name}" else null
        }.getOrElse { "Save not sent: ${it.message}" }
    }

    // ---- Syncthing ----------------------------------------------------------------

    val linked get() = SyncEngine.on(context) || app
    /** The Syncthing app is connected. */
    val app get() = prefs.contains("key")
    fun link(key: String): String {
        val (s, how) = Syncthing.meet(key)
        val mine = watched(s)
        prefs.edit().putString("key", key).putString("base", how.first).putString("print", how.second).apply()
        return if (folders.isEmpty()) "Connected. Now add your save folders." else if (mine.isEmpty()) "Connected, but Syncthing doesn't sync your save folders yet."
            else "Connected. It syncs ${mine.joinToString { it.name }}."
    }
    fun unlink() = prefs.edit().remove("key").remove("base").remove("print").apply()
    /** The synced folders a game waits for and is sent from. */
    private fun watched(s: Syncthing): List<Syncthing.Folder> { val p = paths(); return s.folders().filter { f -> p.any { SaveNames.touches(f.path, it) } || (SyncEngine.on(context) && SyncEngine.waits(context, f)) } }
    private fun syncthing(): Syncthing? = if (SyncEngine.on(context)) SyncEngine.ask(context)
        else prefs.getString("key", null)?.let { Syncthing(Syncthing.App(it, prefs.getString("base", "")!!, prefs.getString("print", null))) }
    fun paths() = folders.mapNotNull { t -> runCatching { Library.pathOf(t, DocumentsContract.getTreeDocumentId(t)) }.getOrNull() }

    // ---- Around a game ----------------------------------------------------------------

    class Ready(val clashes: List<Clash>, val note: String?)

    /**
     * Before a game: the newest saves are waited for, then copied. Nothing
     * here stops a game from starting: what goes wrong is only said.
     */
    fun before(game: Game, tell: (String) -> Unit, skip: () -> Boolean): Ready {
        val notes = ArrayList<String>()
        syncthing()?.let { s ->
            runCatching {
                // FITA's own may have only just been started.
                if (SyncEngine.on(context)) { val end = System.currentTimeMillis() + 8000; while (!skip() && !s.healthy() && System.currentTimeMillis() < end) Thread.sleep(200) }
                val mine = watched(s)
                if (mine.isNotEmpty() && s.online().isNotEmpty()) {
                    val end = System.currentTimeMillis() + 60_000
                    while (!skip()) {
                        val left = mine.map { s.need(it) }
                        if (left.all { it.items == 0L && it.left == 0L }) break
                        tell("Getting your latest saves…  ${SaveNames.size(left.sumOf { it.left })} left")
                        if (System.currentTimeMillis() > end) { notes += "Syncthing is still busy. You're playing with the saves you have."; break }
                        Thread.sleep(600)
                    }
                }
            }.onFailure { notes += it.message ?: "Syncthing can't be asked." }
        }
        val found = runCatching { of(game).also { copy(game, it) } }.onFailure { notes += "Saves not copied: ${it.message}" }.getOrNull() ?: return Ready(emptyList(), notes.firstOrNull())
        val asks = clashes(game, found)
        // One question at a time: Syncthing's first, as it is about the save lying here.
        if (asks.isEmpty() && !skip()) cloud()?.let { c ->
            tell("Asking ${c.name}…")
            return Ready(runCatching { fetch(c, game, found, skip) }.onFailure { notes += it.message ?: "${c.name} can't be reached." }.getOrDefault(emptyList()), notes.firstOrNull())
        }
        return Ready(asks, notes.firstOrNull())
    }

    /** After it: what changed is copied. True when something had. */
    fun after(game: Game): Boolean {
        // The emulator may still be putting its last bytes down.
        Thread.sleep(1200)
        return copy(game)
    }

    /** Then Syncthing sends it. Takes its time, so on a thread of its own. Null: nothing to say. */
    fun send(): String? {
        val s = syncthing() ?: return null
        return runCatching {
            val mine = watched(s); if (mine.isEmpty()) return null
            mine.forEach(s::look)
            val names = s.names(); val me = s.me(); val online = s.online() - me
            val to = mine.flatMap { f -> f.devices.filter { it in online }.map { f to it } }
            if (to.isEmpty()) return "Save copied. It goes to your other devices when one is online."
            val end = System.currentTimeMillis() + 45_000
            while (System.currentTimeMillis() < end) {
                Thread.sleep(1000)
                // A folder can list more than this save: that is all sent when it is done.
                if (to.all { (f, d) -> s.need(f, d).let { it.items == 0L && it.left == 0L } }) return "Your save is on ${to.map { names[it.second] ?: "your other device" }.distinct().joinToString(" and ")}"
            }
            "Your save is on its way"
        }.getOrElse { it.message }
    }

    companion object {
        private const val BIG = 32L shl 20
        private const val KEEP = 12
        const val RIGHTS = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
