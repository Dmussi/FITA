package app.mussi.fita

import android.content.Context
import app.mussi.fita.core.OwnSync
import app.mussi.fita.core.Twin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/** The folders the player keeps the same on every device, through their own Google Drive. */
object DriveSync {
    /** [id]: the folder's in Drive, the same on every device. */
    class Folder(val id: String, val name: String, val path: String, val tag: String)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)
    // Where 1.7.0 kept the key.
    private fun keys(c: Context) = c.applicationContext.getSharedPreferences("saves", Context.MODE_PRIVATE)
    private fun app(c: Context) = Drive.App(c.getString(R.string.drive_id), c.getString(R.string.drive_secret))
    /** This build knows its name at Google. */
    fun ready(c: Context) = app(c).id.isNotBlank()
    fun signed(c: Context) = ready(c) && keys(c).contains("drive")
    fun on(c: Context) = signed(c) && folders(c).isNotEmpty()

    private var made: Drive? = null
    @Synchronized fun drive(c: Context): Drive = made ?: keys(c).let { p -> Drive(app(c), keep = { r -> p.edit().apply { if (r == null) remove("drive") else putString("drive", r) }.apply() }, refresh = p.getString("drive", null)) }.also { made = it }
    /** The next one to sign in may be someone else: nothing is remembered. */
    fun leave(c: Context) { halt = true; busy.lock(); try { drive(c).leave(); prefs(c).edit().clear().apply(); records(c).deleteRecursively() } finally { busy.unlock(); halt = false } }

    // ---- The folders --------------------------------------------------------------

    fun folders(c: Context): List<Folder> = runCatching { JSONArray(prefs(c).getString("folders", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } }.map { Folder(it.getString("id"), it.getString("name"), it.getString("path"), it.optString("tag").ifEmpty { Twin.tag(it.getString("id")) }) } }.getOrDefault(emptyList())
    private fun folders(c: Context, all: List<Folder>) = prefs(c).edit().putString("folders", JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name).put("path", it.path).put("tag", it.tag) }).toString()).apply()
    private fun records(c: Context) = File(c.applicationContext.noBackupFilesDir, "drive")
    private fun record(c: Context, id: String) = File(records(c), id.filter { it.isLetterOrDigit() || it in "-_" })

    /** Why [path] can't be one, or null. */
    fun refused(c: Context, path: String): String? = OwnSync.refused(path) ?: if (!File(path).canWrite()) "FITA can't write in that folder." else
        folders(c).firstOrNull { app.mussi.fita.core.SaveNames.touches(it.path, path) }?.let { "That folder is in ${it.name} already." }
    fun add(c: Context, shared: Drive.Shared, path: String) { record(c, shared.id).delete(); folders(c, folders(c).filter { it.id != shared.id } + Folder(shared.id, shared.name, path, shared.tag)) }
    fun drop(c: Context, id: String) { folders(c, folders(c).filter { it.id != id }); record(c, id).delete(); prefs(c).edit().remove("time:$id").remove("why:$id").apply() }

    // ---- Doing it --------------------------------------------------------------------

    private val busy = ReentrantLock()
    /** A game is played: nothing under it is touched. */
    @Volatile var halt = false
    /** The folder being done, and how far it is. */
    @Volatile var at: Pair<String, String>? = null; private set

    fun time(c: Context, id: String) = prefs(c).getLong("time:$id", 0)
    fun why(c: Context, id: String): String? = prefs(c).getString("why:$id", null)
    /** Long enough ago to look again by itself. */
    fun stale(c: Context) = on(c) && folders(c).any { System.currentTimeMillis() - time(c, it.id) > 10 * 60_000 }

    /**
     * All folders, or [only] one. [receive]: only what is newer there, as
     * before a game. Gives back what to tell the player; null: nothing.
     */
    fun sync(c: Context, receive: Boolean = false, only: String? = null, tell: (String) -> Unit = {}, stop: () -> Boolean = { false }): String? {
        val out = { halt || stop() }
        while (!busy.tryLock(200, TimeUnit.MILLISECONDS)) if (out()) return null
        try {
            var sent = 0; var got = 0; var dropped = 0; var why: String? = null; val both = ArrayList<String>()
            for (f in folders(c).filter { only == null || it.id == only }) {
                if (out()) break
                at = f.id to "Looking"
                val r = runCatching {
                    if (!SyncEngine.allowed(c)) throw Drive.Sorry("Android doesn't let FITA reach your files any more. Allow it again in Android's settings.")
                    Twin(File(f.path), record(c, f.id), drive(c).far(f.id), android.os.Build.MODEL ?: "Android").run(receive, out) { s -> at = f.id to s; tell("${f.name}: $s") }
                }
                val said = r.exceptionOrNull()?.let { it.message ?: "It didn't work." }
                prefs(c).edit().apply { if (said != null) putString("why:${f.id}", said) else { remove("why:${f.id}"); if (!receive && r.getOrNull()?.whole == true) putLong("time:${f.id}", System.currentTimeMillis()) } }.apply()
                r.onSuccess { sent += it.sent; got += it.got; dropped += it.dropped; both += it.both }
                if (said != null && why == null) why = said
            }
            fun n(i: Int) = "$i ${if (i == 1) "file" else "files"}"
            return why?.let { "Google Drive: $it" }
                ?: if (both.isNotEmpty()) "Two devices changed ${both.first().substringAfterLast('/')}. The newer one is in use, the other is beside it."
                else listOfNotNull(if (sent > 0) "${n(sent)} sent" else null, if (got > 0) "${n(got)} received" else null, if (dropped > 0) "${n(dropped)} removed" else null).joinToString(", ").ifEmpty { null }?.let { "Google Drive: $it" }
        } finally { at = null; busy.unlock() }
    }
}
