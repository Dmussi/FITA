package app.mussi.fita

import android.app.Activity
import app.mussi.fita.core.OwnSync
import java.util.concurrent.Executors

/**
 * Settings > Accounts and Saves > Saves > Device to Device: folders that go
 * straight from one of the player's devices to another, with no account. It
 * is FITA's own Syncthing (SyncEngine), with only what is needed on the page;
 * SyncRoom has the rest, for the same folders and devices.
 */
class PairRoom(private val activity: Activity, private val saves: Saves, private val host: SyncRoom.Host) {
    private class Device(val id: String, val name: String, val here: Boolean)
    private class Shared(val f: Syncthing.Folder, val left: Long, val trouble: String?)
    private class Now(val me: String, val devices: List<Device>, val folders: List<Shared>, val asking: Map<String, String>, val offers: List<Syncthing.Offer>, val away: Boolean) {
        fun name(id: String) = devices.firstOrNull { it.id == id }?.name ?: "Another device"
        fun say(d: Device) = if (d.here) "Connected" else "Not Here Now"
        fun say(f: Shared) = if (f.f.paused) "Paused" else if (f.trouble != null) "Needs a Look" else if (f.f.devices.size < 2) "Only Here" else if (f.left > 0) "Syncing…" else "Up to Date"
        val looks get() = devices.map { it.id + it.name + it.here } + folders.map { it.f.id + say(it) } + asking.keys + offers.map { it.id + it.device }
    }
    private val sync get() = SyncEngine.ask(activity)
    private fun now(): Now {
        val s = sync; val me = s.me(); val names = s.names(); val online = s.online()
        return Now(me, names.filter { it.key != me }.map { (id, n) -> Device(id, n, id in online) },
            s.folders(paused = true).map { if (it.paused) Shared(it, 0, null) else Shared(it, s.need(it).left, s.trouble(it)) }, s.asking().filter { it.key !in names }, s.offers(), s.away())
    }

    private fun <T> work(what: String?, job: () -> T, then: (Result<T>) -> Unit) {
        if (what != null) host.busy(what)
        queue.execute { val r = runCatching(job); activity.runOnUiThread { if (what != null) host.busy(null); if (!activity.isDestroyed) then(r) } }
    }
    private fun sorry(e: Throwable) = host.toast(e.message ?: "It didn't work.")
    private fun act(what: String? = null, job: () -> Unit) = work(what, job) { r -> r.onFailure(::sorry); open() }

    /** Looks now and then, and draws the page again when something changed. */
    private fun <T> follow(menu: GlassMenu, seen: T, look: () -> T, again: (T, Int) -> Unit) {
        kotlin.concurrent.thread(isDaemon = true, name = "fita-pair-page") {
            while (true) {
                Thread.sleep(1500); if (!menu.isShowing || activity.isDestroyed) return@thread
                val new = runCatching(look).getOrNull() ?: continue
                if (new != seen) { activity.runOnUiThread { if (menu.isShowing && !activity.isDestroyed) { val at = menu.at; menu.dismiss(); again(new, at) } }; return@thread }
            }
        }
    }

    /** Set while Android's settings are open for it. */
    private var waiting = false
    fun returned() { if (waiting) { waiting = false; if (SyncEngine.allowed(activity)) { SyncEngine.wake(activity); open() } else { SyncEngine.turn(activity, false); host.toast("Without it, FITA can't sync your folders.") } } }

    fun open(at: Int = 0) {
        if (!SyncEngine.can(activity)) { host.toast("This device can't: it needs a 64-bit Android."); return host.back() }
        if (!SyncEngine.on(activity)) return offer()
        if (!SyncEngine.allowed(activity)) {
            GlassMenu(activity, "One thing first", "To sync folders, FITA needs Android's leave to reach your files. It touches only the folders you choose.", R.drawable.capy_thinking)
                .row("Open Android's Settings") { waiting = true; SyncEngine.allow(activity) }.row("Not Now") { SyncEngine.turn(activity, false); host.back() }.open()
            return
        }
        SyncEngine.wake(activity)
        work("One moment…", { SyncEngine.ready(activity); runCatching { now() }.getOrElse { Thread.sleep(900); now() } }) { r ->
            r.onSuccess { page(it, at) }.onFailure { e ->
                GlassMenu(activity, "Device to Device", e.message ?: "It didn't work.", R.drawable.capy_surprised).row("Try Again") { SyncEngine.problem = null; open() }.row("Turn It Off") { SyncEngine.turn(activity, false); host.back() }.row("Back") { host.back() }.open()
            }
        }
    }

    private fun offer() {
        GlassMenu(activity, "Device to Device", "Your folders go straight from one of your devices to another over your Wi-Fi, locked on the way. No account, no cloud, and nobody else in between.\n\nThe devices have to be on at the same time." +
            if (saves.app) "\n\nFITA is connected to the Syncthing app now. Don't sync the same folder with both." else "", R.drawable.capy_happy)
            .row("Turn It On") { SyncEngine.simple(activity, true); SyncEngine.turn(activity, true); open() }
            .row("Back") { host.back() }.open()
    }

    private fun page(n: Now, at: Int) {
        val menu = GlassMenu(activity, "Device to Device", if (n.devices.isEmpty()) "Open this page on both devices, on the same Wi-Fi, and pair them." else if (n.folders.isEmpty()) "Now add a folder, like RetroArch's saves. Your other device asks where it goes there."
            else "These folders are the same on your devices, whenever they're on together.")
        for ((id, name) in n.asking) menu.row("$name Wants to Pair", OwnSync.code(n.me, id)) { sure(id, name, n) }
        for (o in n.offers) menu.row("${n.name(o.device)} Shares ${o.name}", "Add") {
            GlassMenu(activity, "Add ${o.name}?", "Choose the folder it belongs in on this device. It can be one you use already: the two are put together.", R.drawable.capy_excited)
                .row("Choose the Folder") { choose({ open() }) { p -> act("Adding it…") { add(o.id, o.name, p, listOf(o.device)) } } }
                .row("Not Now") { open() }.row("No, Thanks") { act { sync.refuse(o) } }.open()
        }
        for (f in n.folders) menu.row(f.f.name, n.say(f)) { folder(f, n) }
        if (n.devices.isNotEmpty()) menu.row("+  Add Folder") { choose({ open() }) { p -> act("Adding it…") { add(sync.fresh(), OwnSync.label(p), p, n.devices.map { it.id }) } } }
        for (d in n.devices) menu.row(d.name, n.say(d)) { device(d, n) }
        menu.row("+  Pair a Device") { pair() }
        menu.row("Also Away From Home", if (n.away) "On" else "Off") {
            if (n.away) act { sync.away(false) }
            else GlassMenu(activity, "Also away from home?", "Syncthing's public servers then help your devices find each other anywhere. When they can't meet directly, a server passes the files on, locked: it can't read them. Turn it on for each device.", R.drawable.capy_thinking)
                .row("Turn It On") { act { sync.away(true) } }.row("Stay on My Wi-Fi") { open() }.open()
        }
        menu.row("When It Runs", if (SyncEngine.always(activity)) "Always" else "While You Use FITA") { SyncEngine.always(activity, !SyncEngine.always(activity)); SyncEngine.wake(activity); open(menu.at) }
        menu.row("Turn It Off") {
            GlassMenu(activity, "Turn it off?", "Your files stay on every device. Turn it on again and everything is as you left it.", R.drawable.capy_thinking).row("Keep It On") { open() }.row("Turn It Off") { SyncEngine.turn(activity, false); host.back() }.open()
        }
        menu.row("Back") { host.back() }
        menu.open(at)
        follow(menu, n.looks, { now().looks }) { _, i -> work(null, { now() }) { r -> r.onSuccess { page(it, i) }.onFailure { open(i) } } }
    }

    // ---- Two devices meet --------------------------------------------------------------

    private class Near(val id: String, val name: String?)
    private fun near(me: String): List<Near> { val s = sync; val known = s.names().keys; val asking = s.asking(); return (asking.keys + s.near()).filter { it != me && it !in known }.map { Near(it, asking[it]) }.sortedBy { it.id } }

    private fun pair(at: Int = 0): Unit = work(null, { sync.me().let { it to near(it) } }) { r ->
        val (me, all) = r.getOrElse { sorry(it); return@work open() }
        val menu = GlassMenu(activity, "Pair a Device", if (all.isEmpty()) "Open Device to Device on the other one too, on the same Wi-Fi. It shows up here in half a minute or less." else "Look for the same code on both screens, and choose it on both.", R.drawable.capy_thinking)
        for (x in all) menu.row(OwnSync.code(me, x.id), x.name?.let { "$it Is Waiting" } ?: "On This Wi-Fi") { meet(x.id) }
        if (all.isEmpty()) menu.row("Looking…") { pair() }
        menu.row("Back") { open() }.open(at)
        val seen = all.map { it.id + it.name }
        follow(menu, seen, { near(me).map { it.id + it.name } }) { _, i -> pair(i) }
    }

    private fun sure(id: String, name: String, n: Now) {
        GlassMenu(activity, "Pair with $name?", "Only if it's yours, and shows this code too:\n${OwnSync.code(n.me, id)}", R.drawable.capy_excited).row("Pair") { meet(id) }.row("No") { act { sync.refuse(id) } }.open()
    }

    /** Said yes here. They are a pair once the other one did too. */
    private fun meet(id: String): Unit = work(null, { val s = sync; s.add(id, ""); s.me() to (id in s.online()) }) { r ->
        val (me, here) = r.getOrElse { sorry(it); return@work open() }
        if (here) return@work met(id)
        val menu = GlassMenu(activity, OwnSync.code(me, id), "Now choose this code on the other device.", R.drawable.capy_thinking).row("Cancel") { act { sync.drop(id) } }
        menu.open()
        follow(menu, false, { id in sync.online() }) { _, _ -> met(id) }
    }

    private fun met(id: String): Unit = work(null, { Thread.sleep(500); now() }) { r ->
        val n = r.getOrElse { sorry(it); return@work open() }
        val name = n.name(id); val mine = n.folders.filter { id !in it.f.devices }
        if (mine.isEmpty()) { host.toast("Paired with $name"); return@work open() }
        GlassMenu(activity, "Paired with $name", "Share your folders with it too? ${mine.joinToString { it.f.name }}.", R.drawable.capy_excited)
            .row(if (mine.size == 1) "Share It" else "Share Them All") { act("Sharing…") { mine.forEach { sync.share(it.f, id, true) } } }.row("Not Now") { open() }.open()
    }

    // ---- Folders and devices --------------------------------------------------------------

    private fun choose(none: () -> Unit, then: (String) -> Unit) = host.folder(none, then)
    private fun add(id: String, name: String, path: String, devices: List<String>) {
        SyncEngine.add(activity, id, name, path, "sendreceive", "trashcan", devices)
        // Whoever adds a folder here wants the newest before a game, whatever it is called.
        sync.folders(paused = true).firstOrNull { it.id == id }?.let { SyncEngine.waits(activity, it, true) }
    }

    private fun folder(f: Shared, n: Now) {
        val menu = GlassMenu(activity, f.f.name, listOfNotNull(f.trouble, OwnSync.inside(f.f.path), "Which devices have it?").joinToString("\n"))
        for (d in n.devices) (d.id in f.f.devices).let { has -> menu.row(d.name, if (has) "✓" else null) { act { sync.share(f.f, d.id, !has) } } }
        menu.row("Sync Now") { act("Looking…") { if (f.f.paused) sync.change(f.f, org.json.JSONObject().put("paused", false)); sync.look(f.f) } }
        menu.row("Remove") { GlassMenu(activity, "Stop syncing ${f.f.name}?", "Nothing is deleted, here or on your other devices.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Remove") { act { sync.drop(f.f) } }.open() }
        menu.row("Back") { open() }.open()
    }

    private fun device(d: Device, n: Now) {
        val has = n.folders.filter { d.id in it.f.devices }
        GlassMenu(activity, d.name, (if (d.here) "It's connected." else "It isn't here now. It has to be on, with FITA open, on the same Wi-Fi.") + if (has.isEmpty()) "" else "\nIt has ${has.joinToString { it.f.name }}.")
            .row("Remove") { GlassMenu(activity, "Remove ${d.name}?", "The files stay on both. They just stop syncing.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Remove") { act { sync.drop(d.id) } }.open() }
            .row("Back") { open() }.open()
    }

    private companion object { val queue = Executors.newSingleThreadExecutor { Thread(it, "fita-pair").apply { isDaemon = true } }!! }
}
