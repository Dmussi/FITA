package app.mussi.fita

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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
    fun of(game: Game): List<Found> = ArrayList<Found>().also { all -> for (t in folders) look(t, DocumentsContract.getTreeDocumentId(t), game, 2, all) }.distinctBy { it.doc }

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
        val time = System.currentTimeMillis(); val next = File(dir(game), "new").apply { deleteRecursively(); check(mkdirs()) { "There is no room to copy the saves." } }
        val list = JSONArray()
        for ((i, p) in bytes.withIndex()) {
            java.io.FileOutputStream(File(next, "$i")).use { it.write(p.second); it.fd.sync() }
            list.put(JSONObject().put("name", p.first.name).put("print", print(p.second)).put("tree", p.first.tree.toString()).put("parent", p.first.parent).put("time", p.first.time))
        }
        File(next, "list.json").writeText(list.toString())
        // Only whole copies get a number.
        check(next.renameTo(File(dir(game), "$time"))) { "The saves couldn't be copied." }
        for (t in SaveNames.old(before.map { it.time } + time, KEEP)) File(dir(game), "$t").deleteRecursively()
        return true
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

    class Clash(val ours: Found, val other: Found, val by: SaveNames.Conflict)

    fun clashes(found: List<Found>): List<Clash> = found.mapNotNull { f ->
        val c = SaveNames.conflict(f.name) ?: return@mapNotNull null
        found.firstOrNull { it.name == c.original && it.parent == f.parent && it.tree == f.tree }?.let { Clash(it, f, c) }
    }

    /** Keeps one of the two. Both are in FITA's copies before anything changes. */
    fun settle(game: Game, clash: Clash, other: Boolean) {
        copy(game)
        val now = copies(game).firstOrNull()?.files.orEmpty().map { it.name }
        check(clash.ours.name in now && clash.other.name in now) { "The saves couldn't be copied, so nothing was changed." }
        if (other) write(clash.ours.tree, clash.ours.parent, clash.ours.name, read(clash.other.doc))
        DocumentsContract.deleteDocument(context.contentResolver, clash.other.doc)
    }

    // ---- Syncthing ----------------------------------------------------------------

    val linked get() = prefs.contains("key")
    fun link(key: String): String {
        val (s, how) = Syncthing.meet(key)
        val mine = s.folders(paths())
        prefs.edit().putString("key", key).putString("base", how.first).putString("print", how.second).apply()
        return if (folders.isEmpty()) "Connected. Now add your save folders." else if (mine.isEmpty()) "Connected, but Syncthing doesn't sync your save folders yet."
            else "Connected. It syncs ${mine.joinToString { it.name }}."
    }
    fun unlink() = prefs.edit().remove("key").remove("base").remove("print").apply()
    private fun syncthing(): Syncthing? = prefs.getString("key", null)?.let { Syncthing(it, prefs.getString("base", "")!!, prefs.getString("print", null)) }
    private fun paths() = folders.mapNotNull { t -> runCatching { Library.pathOf(t, DocumentsContract.getTreeDocumentId(t)) }.getOrNull() }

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
                val mine = s.folders(paths())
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
        val found = runCatching { of(game).also { copy(game, it) } }.onFailure { notes += "Saves not copied: ${it.message}" }.getOrDefault(emptyList())
        return Ready(clashes(found), notes.firstOrNull())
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
            val mine = s.folders(paths()); if (mine.isEmpty()) return null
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
