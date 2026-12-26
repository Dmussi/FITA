package app.mussi.fita

import android.app.Activity
import app.mussi.fita.core.OwnSync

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
            GlassMenu(activity, "Add ${o.name}?", "Choose the folder it belongs in on this device. What is in both is compared, and nothing is lost.", R.drawable.capy_excited)
                .row("Choose the Folder") { choose(there) { p -> join(o, p) } }.row("Not Now") { page(there) }.open()
        }
        menu.row("+  Add Folder") { choose(there) { p -> name(p, there.orEmpty()) } }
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

    /** A new one. When Drive has one of that name, it is probably that. */
    private fun name(path: String, there: List<Drive.Shared>) {
        val mine = DriveSync.folders(activity).map { it.id }
        GlassAsk(activity, "What is it called?", "Your other devices see this name, and so does your Drive.", "Name", start = OwnSync.label(path).replace('/', ' ')) { t ->
            val name = t.trim().replace('/', ' ').take(60).ifEmpty { OwnSync.label(path).replace('/', ' ') }
            val twin = there.firstOrNull { it.name.equals(name, true) && it.id !in mine }
            fun new() = work("Adding it…", { DriveSync.drive(activity).share(name) }) { r -> r.onSuccess { join(it, path) }.onFailure { sorry(it); page(there) } }
            if (twin == null) new() else GlassMenu(activity, "Is it the same one?", "Your Drive has a folder called ${twin.name} from another device.", R.drawable.capy_thinking)
                .row("Yes, Keep Them the Same") { join(twin, path) }.row("No, a New One") { new() }.open()
        }.show()
    }

    private fun join(s: Drive.Shared, path: String) { DriveSync.add(activity, s, path); now(s.id) { open() } }

    /** Goes on behind the menus. */
    private fun now(id: String?, then: () -> Unit) {
        work(null, { DriveSync.sync(activity, only = id) }) { r -> host.toast(r.getOrElse { it.message } ?: "Everything is up to date.") }
        then()
    }

    private fun folder(f: DriveSync.Folder, there: List<Drive.Shared>?) {
        val time = DriveSync.time(activity, f.id)
        GlassMenu(activity, f.name, listOfNotNull(DriveSync.why(activity, f.id), OwnSync.inside(f.path), if (time > 0) "Last synced ${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(time))}" else null).joinToString("\n"))
            .row("Sync Now") { now(f.id) { page(there) } }
            .row("Remove") {
                GlassMenu(activity, "Stop syncing ${f.name}?", "Nothing is deleted, here or in your Drive.", R.drawable.capy_thinking).row("Keep It") { page(there) }.row("Remove") { DriveSync.drop(activity, f.id); page(there) }.open()
            }
            .row("Back") { page(there) }.open()
    }
}
