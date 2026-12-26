package app.mussi.fita

import android.app.Activity
import app.mussi.fita.core.OwnSync
import app.mussi.fita.core.Twin

/** Settings > Accounts and Saves > Saves > Google Drive, once signed in: which folders are the same on every device. */
class DriveRoom(private val activity: Activity, private val host: SyncRoom.Host) {
    private fun <T> work(what: String?, job: () -> T, then: (Result<T>) -> Unit) {
        if (what != null) host.busy(what)
        kotlin.concurrent.thread(isDaemon = true, name = "fita-drive") { val r = runCatching(job); activity.runOnUiThread { if (what != null) host.busy(null); if (!activity.isDestroyed) then(r) } }
    }
    private fun sorry(e: Throwable) = host.toast(e.message ?: "It didn't work.")

    /** Set while Android's settings are open for it. */
    private var waiting = false
    fun returned() { if (waiting) { waiting = false; if (SyncEngine.allowed(activity)) open() else host.toast("Without it, FITA can't sync your folders.") } }

    fun open() {
        if (!SyncEngine.allowed(activity)) {
            GlassMenu(activity, "One thing first", "To sync folders, FITA needs Android's leave to reach your files. It touches only the folders you choose.", R.drawable.capy_thinking)
                .row("Open Android's Settings") { waiting = true; SyncEngine.allow(activity) }.row("Not Now") { host.back() }.open()
            return
        }
        work("Asking Google Drive…", { DriveSync.drive(activity).shared() }) { r -> r.onFailure(::sorry); page(r.getOrNull()) }
    }

    private fun say(f: DriveSync.Folder): String = if (DriveSync.at?.first == f.id) "Syncing…" else if (DriveSync.why(activity, f.id) != null) "Needs a Look" else if (DriveSync.time(activity, f.id) == 0L) "Not Yet Synced" else "Up to Date"

    private fun page(there: List<Drive.Shared>?, at: Int = 0) {
        if (!DriveSync.signed(activity)) return host.back()
        val mine = DriveSync.folders(activity); val others = there.orEmpty().filter { t -> mine.none { it.id == t.id } }
        val menu = GlassMenu(activity, "Google Drive", if (mine.isEmpty() && others.isEmpty()) "Add a folder, like RetroArch's saves or states. FITA keeps a copy of all of it in your Drive. Then add it on your other devices too."
            else "These folders are the same on every device that has them. FITA looks when it opens, before a game and after it.")
        for (f in mine) menu.row(f.name, say(f)) { folder(f, there) }
        for (o in others) menu.row(o.name, "In Drive, Not Here") {
            GlassMenu(activity, "Add ${o.name}?", "ID ${o.tag}\nChoose the folder it belongs in on this device. What is in both is compared, and nothing is lost.", R.drawable.capy_excited)
                .row("Choose the Folder") { choose(there) { p -> join(o, p) } }.row("Not Now") { page(there) }.open()
        }
        menu.row("+  Add Folder") { if (there == null) { host.toast("Google Drive can't be reached."); page(null) } else choose(there) { p -> form(Draft(p, OwnSync.label(p).replace('/', ' '), Twin.tag()), there) } }
        if (mine.isNotEmpty()) menu.row("Sync Now") { now(null) { page(there) } }
        menu.row("Sign Out") {
            GlassMenu(activity, "Sign out of Google Drive?", "Your files stay here, and in your Drive.", R.drawable.capy_thinking).row("Stay") { page(there) }
                .row("Sign Out") { work("Signing out…", { DriveSync.leave(activity) }) { host.toast("Signed out. Your files stay where they are."); host.back() } }.open()
        }
        menu.row("Back") { host.back() }
        menu.open(at)
        // The words beside the folders change while it works.
        val seen = mine.map(::say)
        kotlin.concurrent.thread(isDaemon = true, name = "fita-drive-page") {
            while (true) {
                Thread.sleep(700); if (!menu.isShowing || activity.isDestroyed) return@thread
                if (DriveSync.folders(activity).map(::say) != seen) { activity.runOnUiThread { if (menu.isShowing && !activity.isDestroyed) { val i = menu.at; menu.dismiss(); page(there, i) } }; return@thread }
            }
        }
    }

    private fun choose(there: List<Drive.Shared>?, then: (String) -> Unit) = host.folder({ page(there) }) { p ->
        val no = DriveSync.refused(activity, p)
        if (no != null) { host.toast(no); page(there) }
        else if (!SyncEngine.on(activity)) then(p)
        // Both can look after one folder, but then two are at it.
        else work("Looking…", { runCatching { SyncEngine.ask(activity).folders(paused = true).filter { !it.paused }.firstOrNull { app.mussi.fita.core.SaveNames.touches(it.path, p) }?.name }.getOrNull() }) { r ->
            val name = r.getOrNull() ?: return@work then(p)
            GlassMenu(activity, "Syncthing has this folder", "It's in $name. Both can work side by side to try Google Drive out. In the long run, use one of the two for a folder.", R.drawable.capy_thinking)
                .row("Add It Anyway") { then(p) }.row("Don't") { page(there) }.open()
        }
    }

    /** A folder being added. */
    private class Draft(var path: String, var name: String, var tag: String)
    private fun short(path: String) = OwnSync.inside(path).let { if (it.length > 34) "…" + it.takeLast(33) else it }

    /** The ID says which folder it is: one that is in Drive already is joined, any other is new. */
    private fun form(d: Draft, there: List<Drive.Shared>, at: Int = 0) {
        val twin = there.firstOrNull { it.tag.equals(d.tag, true) }
        val menu = GlassMenu(activity, "Add Folder", if (twin != null) "This ID is ${twin.name}, which is in your Drive already. The two are put together, and nothing is lost." else "The ID is the same on every device that has this folder. On the next device, choose it from the list or type its ID.")
        menu.row("Folder", short(d.path)) { choose(there) { p -> d.path = p; form(d, there) } }
        menu.row("Name", twin?.name ?: d.name) { if (twin != null) form(d, there, 1) else GlassAsk(activity, "What is it called?", "Your other devices see this name, and so does your Drive.", "Name", start = d.name) { t -> t.trim().replace('/', ' ').take(60).let { if (it.isNotEmpty()) d.name = it }; form(d, there, 1) }.show() }
        menu.row("Folder ID", twin?.tag ?: d.tag) { GlassAsk(activity, "Folder ID", "Letters, numbers and lines. Type one that is in your Drive to join that folder.", "ID", start = d.tag) { t -> Twin.tagged(t)?.let { d.tag = it } ?: host.toast("Only letters, numbers, - _ and ."); form(d, there, 2) }.show() }
        menu.row("Add It") {
            if (twin != null && DriveSync.folders(activity).any { it.id == twin.id }) { host.toast("${twin.name} is on this device already."); form(d, there, 2) }
            else if (twin != null) join(twin, d.path)
            else work("Adding it…", { DriveSync.drive(activity).share(d.name, d.tag) }) { r -> r.onSuccess { join(it, d.path) }.onFailure { sorry(it); form(d, there, 3) } }
        }
        menu.row("Cancel") { page(there) }
        menu.open(at)
    }

    private fun join(s: Drive.Shared, path: String) { DriveSync.add(activity, s, path); now(s.id) { open() } }

    /** Goes on behind the menus. */
    private fun now(id: String?, then: () -> Unit) {
        work(null, { DriveSync.sync(activity, only = id) }) { r -> host.toast(r.getOrElse { it.message } ?: "Everything is up to date.") }
        then()
    }

    private fun folder(f: DriveSync.Folder, there: List<Drive.Shared>?) {
        val time = DriveSync.time(activity, f.id)
        GlassMenu(activity, f.name, listOfNotNull(DriveSync.why(activity, f.id), OwnSync.inside(f.path), "ID ${f.tag}", if (time > 0) "Last synced ${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(time))}" else null).joinToString("\n"))
            .row("Sync Now") { now(f.id) { page(there) } }
            .row("Remove") {
                GlassMenu(activity, "Stop syncing ${f.name}?", "Nothing is deleted, here or in your Drive.", R.drawable.capy_thinking).row("Keep It") { page(there) }.row("Remove") { DriveSync.drop(activity, f.id); page(there) }.open()
            }
            .row("Back") { page(there) }.open()
    }
}
