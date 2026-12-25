package app.mussi.fita

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.mussi.fita.core.Mirror
import org.json.JSONObject
import java.io.File

/**
 * "Fill the Black Bars": puts FITA's shader in RetroArch's config folder and
 * turns it on for the cores that draw flat pictures (core/Mirror.kt). What was
 * there is kept in FITA and comes back when it's turned off.
 */
class Bars(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("bars", Context.MODE_PRIVATE)
    private val kept = File(this.context.filesDir, "bars.json")
    private val files get() = context.contentResolver

    val on get() = prefs.getBoolean("on", false)
    var light: Mirror.Light get() = Mirror.Light.entries[prefs.getInt("light", 1).coerceIn(0, 2)]; set(v) = prefs.edit().putInt("light", v.ordinal).apply()
    var line: Mirror.Line get() = Mirror.Line.entries[prefs.getInt("line", 1).coerceIn(0, 2)]; set(v) = prefs.edit().putInt("line", v.ordinal).apply()
    var grid: Mirror.Grid get() = Mirror.Grid.entries[prefs.getInt("grid", 0).coerceIn(0, 2)]; set(v) = prefs.edit().putInt("grid", v.ordinal).apply()
    private val tree: Uri? get() = prefs.getString("tree", null)?.let(Uri::parse)
    val ready get() = tree != null
    fun uses(folder: Uri) = folder == tree

    /** Google Play's RetroArch may not read a folder that others write in. */
    fun blind(): Boolean = Emulators.retroArch(context)?.let { pkg ->
        val asks = runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList() }.getOrNull() ?: return false
        "android.permission.READ_EXTERNAL_STORAGE" !in asks && "android.permission.MANAGE_EXTERNAL_STORAGE" !in asks
    } ?: false

    // ---- Files -----------------------------------------------------------------

    private class Doc(val id: String, val folder: Boolean)
    private fun list(dir: String): Map<String, Doc> {
        val all = HashMap<String, Doc>()
        (files.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null)
            ?: error("RetroArch's folder can't be read. Choose it again.")).use { q ->
            while (q.moveToNext()) all[q.getString(1) ?: continue] = Doc(q.getString(0) ?: continue, q.getString(2) == Document.MIME_TYPE_DIR)
        }
        return all
    }
    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun make(dir: String, type: String, name: String): String =
        DocumentsContract.getDocumentId(DocumentsContract.createDocument(files, uri(dir), type, name) ?: error("$name couldn't be made."))
    private fun folder(dir: String, name: String, there: Map<String, Doc>) = there[name]?.also { check(it.folder) { "$name isn't a folder." } }?.id ?: make(dir, Document.MIME_TYPE_DIR, name)
    private fun read(d: Doc) = (files.openInputStream(uri(d.id)) ?: error("A file can't be read.")).use { it.readBytes().toString(Charsets.UTF_8) }
    private fun write(dir: String, name: String, text: String, there: Map<String, Doc>) {
        val d = there[name]
        if (d != null && read(d) == text) return
        (files.openOutputStream(uri(d?.id ?: make(dir, "application/octet-stream", name)), "wt") ?: error("$name can't be written.")).use { it.write(text.toByteArray()) }
    }
    private fun drop(d: Doc) { DocumentsContract.deleteDocument(files, uri(d.id)) }

    /** The player's choice: RetroArch's folder, or the config folder in it. Else why not. */
    fun choose(chosen: Uri): String? {
        val was = prefs.getString("tree", null)
        prefs.edit().putString("tree", chosen.toString()).apply()
        val top = DocumentsContract.getTreeDocumentId(chosen); val name = top.substringAfterLast('/').substringAfterLast(':')
        val config = runCatching { when {
            name.equals("config", true) -> top
            name.equals("RetroArch", true) -> folder(top, "config", list(top))
            else -> list(top).let { l -> if (l["config"]?.folder == true && ("saves" in l || "states" in l || "system" in l)) l.getValue("config").id else null }
        } }.getOrNull()
        prefs.edit().apply { if (config == null) putString("tree", was) else putString("config", config) }.apply()
        return if (config == null) "That isn't RetroArch's folder. It's called RetroArch, and it's usually in the device's own storage." else null
    }

    // ---- On and off --------------------------------------------------------------

    private fun book() = runCatching { JSONObject(kept.readText()) }.getOrDefault(JSONObject())
    private fun keep(o: JSONObject) { val next = File(kept.path + ".new"); next.writeText(o.toString()); check(next.renameTo(kept)) { "FITA has no room to keep your settings." } }

    @Suppress("DEPRECATION") private fun version() = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
    private fun shader(config: String, top: Map<String, Doc>) {
        val home = folder(config, Mirror.HOME, top); val inside = list(home)
        for (f in Mirror.files) write(home, f, context.assets.open("mirror/$f").use { it.readBytes().toString(Charsets.UTF_8) }, inside)
        prefs.edit().putInt("made", version()).apply()
    }
    /** Not on the main thread. A newer FITA can have a better shader. The cores' presets stay as they are. */
    fun renew() {
        if (!on || prefs.getInt("made", 0) == version()) return
        val config = prefs.getString("config", null) ?: return
        shader(config, list(config))
    }

    /** Not on the main thread. Again after a choice changed. */
    fun turnOn() {
        val config = prefs.getString("config", null) ?: error("Choose RetroArch's folder first.")
        val top = list(config); val book = book()
        shader(config, top)
        // From here on it has to be undone, also if it stops halfway.
        prefs.edit().putBoolean("on", true).apply()
        for (core in Mirror.cores.keys) {
            val fresh = top[core] == null
            val dir = folder(config, core, top); val there = if (fresh) emptyMap() else list(dir)
            val cfg = there["$core.cfg"]?.let(::read)
            if (!book.has(core)) {
                // What was there, before anything of it changes.
                val o = JSONObject().put("fresh", fresh).put("cfg", cfg ?: JSONObject.NULL)
                for (k in Mirror.kinds) o.put(k, there["$core.$k"]?.let(::read)?.takeIf { !Mirror.ours(it) } ?: JSONObject.NULL)
                book.put(core, o); keep(book)
            }
            for (k in Mirror.kinds) write(dir, "$core.$k", Mirror.preset(core, k, light, line, grid), there)
            write(dir, "$core.cfg", Mirror.with(cfg), there)
        }
    }

    /** Not on the main thread. Everything as it was, and what the player changed since stays. */
    fun turnOff() {
        val config = prefs.getString("config", null) ?: return
        val top = list(config); val book = book()
        for (core in Mirror.cores.keys) {
            val dir = top[core]?.id; val was = book.optJSONObject(core)
            if (dir != null) {
                val there = list(dir)
                fun old(k: String) = if (was == null || was.isNull(k)) null else was.getString(k)
                for (k in Mirror.kinds) { val d = there["$core.$k"] ?: continue; if (Mirror.ours(read(d))) old(k)?.let { write(dir, "$core.$k", it, there) } ?: drop(d) }
                if (was != null) there["$core.cfg"]?.let { d -> Mirror.without(read(d), old("cfg"))?.let { write(dir, "$core.cfg", it, there) } ?: drop(d) }
                if (was?.optBoolean("fresh") == true && list(dir).isEmpty()) drop(Doc(dir, true))
            }
            if (was != null) { book.remove(core); keep(book) }
        }
        top[Mirror.HOME]?.let { h -> val inside = list(h.id); for (f in Mirror.files) inside[f]?.let(::drop); if (list(h.id).isEmpty()) drop(h) }
        prefs.edit().putBoolean("on", false).apply()
    }
}
