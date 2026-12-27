package app.mussi.fita

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.concurrent.Executors

/** Menu > Sync Saves > Syncthing: FITA's own, from turning it on to who gets which folder. */
class SyncRoom(private val activity: Activity, private val saves: Saves, private val host: Host) {
    interface Host {
        /** Shows that something takes a moment; null: it is done. */
        fun busy(what: String?)
        fun toast(what: String)
        /** Asks for a folder on this device; hears its path, or that none was chosen. */
        fun folder(none: () -> Unit, then: (String) -> Unit)
        fun app()
        fun back()
    }

    private class Device(val id: String, val name: String, val here: Boolean, val done: Double, val paused: Boolean)
    private class Shared(val f: Syncthing.Folder, val left: Long, val trouble: String?)
    private class Now(val me: String, val name: String, val devices: List<Device>, val folders: List<Shared>, val asking: Map<String, String>, val offers: List<Syncthing.Offer>, val away: Boolean) {
        fun name(device: String) = devices.firstOrNull { it.id == device }?.name ?: device.take(7)
        /** Drawn again only when this changes. */
        val looks get() = listOf(name) + devices.map { "${it.id}${it.name}${say(it)}" } + folders.map { "${it.f.id}${it.f.devices.size}${say(it)}" } + asking.keys + offers.map { it.id + it.device }
        fun say(d: Device) = if (d.paused) "Paused" else if (!d.here) "Disconnected" else if (d.done >= 99.995) "Up to Date" else "${d.done.toInt()}%"
        fun say(f: Shared) = if (f.f.paused) "Paused" else f.trouble?.let { "Needs a Look" } ?: if (f.f.devices.size < 2) "Not Shared" else if (f.left > 0) "${app.mussi.fita.core.SaveNames.size(f.left)} to come" else "Up to Date"
    }

    private val sync get() = SyncEngine.ask(activity)
    private fun now(): Now {
        val s = sync; val me = s.me(); val names = s.names(); val online = s.online(); val paused = s.paused()
        return Now(me, names[me] ?: "This device", names.filter { it.key != me }.map { (id, n) -> Device(id, n, id in online, if (id in online) s.done(id) else 0.0, id in paused) },
            s.folders(paused = true).map { if (it.paused) Shared(it, 0, null) else Shared(it, s.need(it).left, s.trouble(it)) }, s.asking().filter { it.key !in names }, s.offers(), s.away())
    }

    /** Off the main thread, then back on it. */
    private fun <T> work(what: String? = null, job: () -> T, then: (Result<T>) -> Unit) {
        if (what != null) host.busy(what)
        queue.execute { val r = runCatching(job); activity.runOnUiThread { if (what != null) host.busy(null); if (!activity.isDestroyed) then(r) } }
    }
    /** Does it, says what went wrong, and shows the page again. */
    private fun act(what: String? = null, page: () -> Unit = { open() }, job: () -> Unit) = work(what, job) { r -> r.onFailure { host.toast(it.message ?: "It didn't work.") }; page() }

    fun open(at: Int = 0) {
        if (!SyncEngine.can(activity)) return host.app()
        if (!SyncEngine.on(activity)) return offer()
        if (!SyncEngine.allowed(activity)) return leave()
        SyncEngine.wake(activity)
        fun ready(tries: Int): Now { while (!SyncEngine.settled(activity) || !sync.healthy()) { SyncEngine.problem?.let { throw Syncthing.Sorry("Syncthing stopped: $it") }; if (System.currentTimeMillis() > until) throw Syncthing.Sorry("Syncthing takes long to start. Try again in a moment."); Thread.sleep(250) }
            return runCatching { now() }.getOrElse { if (tries > 0) { Thread.sleep(700); ready(tries - 1) } else throw it } }
        until = System.currentTimeMillis() + 25_000
        work("Asking Syncthing…", { ready(3) }) { r -> r.onSuccess { page(it, at) }.onFailure { host.toast(it.message ?: "It didn't work."); stuck(it.message ?: "It didn't work.") } }
    }
    private var until = 0L

    private fun offer() {
        val other = listOf("com.github.catfriend1.syncthingfork", "com.nutomic.syncthingandroid").any { runCatching { activity.packageManager.getApplicationInfo(it, 0).enabled }.getOrDefault(false) }
        GlassMenu(activity, "Syncthing", "The real Syncthing, inside FITA. You choose the folders and the devices, and no other app is needed." +
            if (other || saves.app) "\n\nYou have the Syncthing app too. Don't sync the same folder with both: take it out of the app first." else "", R.drawable.capy_happy)
            .row("Turn It On") { SyncEngine.turn(activity, true); if (SyncEngine.allowed(activity)) open() else leave() }
            // Only for who connected it before Syncthing was in FITA: to let go of it.
            .apply { if (saves.app) row("Syncthing App", "Connected") { host.app() } }
            .row("Back") { host.back() }.open()
    }

    /** Set while Android's settings are open for it. */
    var waiting = false; private set
    private fun leave() {
        GlassMenu(activity, "One thing first", "To sync folders, FITA needs Android's leave to reach your files. It touches only the folders you choose.", R.drawable.capy_thinking)
            .row("Open Android's Settings") { waiting = true; SyncEngine.allow(activity) }
            .row("Not Now") { SyncEngine.turn(activity, false); host.back() }.open()
    }
    /** FITA is in front again. */
    fun returned() { if (waiting) { waiting = false; if (SyncEngine.allowed(activity)) { SyncEngine.wake(activity); open() } else { SyncEngine.turn(activity, false); host.toast("Without it, Syncthing stays off.") } } }

    private fun stuck(why: String) { GlassMenu(activity, "Syncthing", why, R.drawable.capy_surprised).row("Try Again") { SyncEngine.problem = null; SyncEngine.wake(activity); open() }.row("Turn It Off") { SyncEngine.turn(activity, false); host.back() }.row("Back") { host.back() }.open() }

    /** Looks now and then, and draws the page again when something changed. */
    private fun <T> follow(menu: GlassMenu, seen: T, look: () -> T, again: (Int) -> Unit) {
        kotlin.concurrent.thread(isDaemon = true, name = "fita-sync-page") {
            while (true) {
                Thread.sleep(2000)
                if (!menu.isShowing || activity.isDestroyed) return@thread
                val new = runCatching(look).getOrNull() ?: continue
                if (new != seen) { activity.runOnUiThread { if (menu.isShowing && !activity.isDestroyed) { val at = menu.at; menu.dismiss(); again(at) } }; return@thread }
            }
        }
    }

    private fun page(n: Now, at: Int) {
        val menu = GlassMenu(activity, "Syncthing", "This is ${n.name}, ${n.me.take(7)}.")
        for ((id, name) in n.asking) menu.row("$name Wants to Connect", id.take(7)) {
            GlassMenu(activity, "Connect with $name?", "Only if it's yours. Its ID starts with ${id.take(7)}. You choose what to share with it next.", R.drawable.capy_excited)
                .row("Connect") { connected(id, name) }
                .row("No") { act { sync.refuse(id) } }.open()
        }
        for (o in n.offers) menu.row("${n.name(o.device)} Shares ${o.name}", "Add") {
            GlassMenu(activity, "${n.name(o.device)} shares ${o.name}", "Add it, and choose the folder it goes to on this device.", R.drawable.capy_excited)
                .row("Add It") { form(Draft(o.id, o.name, "", offered = true).apply { devices += o.device }, n) }
                .row("No") { act { sync.refuse(o) } }.open()
        }
        for (f in n.folders) menu.row(f.f.name, n.say(f)) { folder(f, n) }
        menu.row("+  Add Folder") { work(null, { sync.fresh() }) { r -> r.onSuccess { form(Draft(it, "", ""), n) }.onFailure { open() } } }
        for (d in n.devices) menu.row(d.name, n.say(d)) { device(d, n) }
        menu.row("+  Add Device") { connect() }
        menu.row("Show This Device's ID") { code(n.me) }
        menu.row("Open Syncthing's Own Page", "Everything") { runCatching { SyncPage(activity) { open() }.show() }.onFailure { host.toast("This device has no web view."); open() } }
        menu.row("When It Runs", if (SyncEngine.always(activity)) "Always" else "While You Use FITA") { SyncEngine.always(activity, !SyncEngine.always(activity)); SyncEngine.wake(activity); open(menu.at) }
        menu.row("Away From Home", if (n.away) "On" else "Off") { act { sync.away(!n.away) } }
        menu.row("Turn It Off") {
            GlassMenu(activity, "Turn Syncthing off?", "Your files stay on every device. Turn it on again and everything is as you left it.", R.drawable.capy_thinking).row("Keep It On") { open() }.row("Turn It Off") { SyncEngine.turn(activity, false); host.back() }.open()
        }
        menu.row("Back") { host.back() }
        menu.open(at)
        follow(menu, n.looks, { now().looks }) { open2(it) }
    }

    /** A device joins with nothing shared: its page is next, to choose. */
    private fun connected(id: String, name: String, tell: String? = null): Unit = work("Connecting…", { sync.add(id, name); now() }) { r ->
        r.onSuccess { n -> if (tell != null) host.toast(tell); n.devices.firstOrNull { it.id == id }?.let { device(it, n) } ?: open() }.onFailure { host.toast(it.message ?: "It didn't work."); open() }
    }

    // ---- A folder -------------------------------------------------------------------

    /** A folder being added. */
    private class Draft(var id: String, var name: String, var path: String, val offered: Boolean = false) { var type = TYPES[0].first; var versions = "trashcan"; val devices = HashSet<String>() }

    private fun <T> next(all: List<Pair<T, String>>, now: T) = all[(all.indexOfFirst { it.first == now } + 1) % all.size].first

    private fun form(d: Draft, n: Now, at: Int = 0) {
        val menu = GlassMenu(activity, if (d.offered) "Add ${d.name}" else "Add Folder", if (d.offered) "The ID stays the same on both devices. That's how they know it's the same folder." else "Any folder you like. The other device is asked to add it too.")
        menu.row("Folder", if (d.path.isEmpty()) "Choose" else short(d.path)) { host.folder({ form(d, n, 0) }) { p -> d.path = p; if (d.name.isEmpty()) d.name = app.mussi.fita.core.OwnSync.label(p); form(d, n, 0) } }
        menu.row("Name", d.name.ifEmpty { "None" }) { GlassAsk(activity, "What is it called?", "The other device sees this name when it's offered the folder.", "Name", start = d.name) { t -> d.name = t.trim(); form(d, n, 1) }.show() }
        menu.row("Folder ID", d.id) { if (d.offered) form(d, n, 2) else GlassAsk(activity, "Folder ID", "The same on every device that has this folder.", "ID", start = d.id) { t -> if (t.isNotBlank()) d.id = t.trim(); form(d, n, 2) }.show() }
        menu.row("Type", TYPES.first { it.first == d.type }.second) { d.type = next(TYPES, d.type); form(d, n, 3) }
        menu.row("Old Versions", VERSIONS.first { it.first == d.versions }.second) { d.versions = next(VERSIONS, d.versions); form(d, n, 4) }
        n.devices.forEachIndexed { i, x -> menu.row("Share with ${x.name}", if (x.id in d.devices) "✓" else null) { if (!d.devices.add(x.id)) d.devices.remove(x.id); form(d, n, 5 + i) } }
        menu.row("Add It") {
            if (d.path.isEmpty()) { host.toast("Choose the folder first."); form(d, n, 0) }
            else work("Adding it…", { SyncEngine.add(activity, d.id, d.name.ifEmpty { d.id }, d.path, d.type, d.versions, d.devices) }) { r -> r.onSuccess { open() }.onFailure { host.toast(it.message ?: "It didn't work."); form(d, n, 0) } }
        }
        menu.row("Cancel") { open() }
        menu.open(at)
    }
    private fun short(path: String) = app.mussi.fita.core.OwnSync.inside(path).let { if (it.length > 34) "…" + it.takeLast(33) else it }

    /** The same page with what is new, without a word about waiting. */
    private fun open2(at: Int): Unit = work(null, { now() }) { r -> r.onSuccess { page(it, at) }.onFailure { open(at) } }

    private fun connect(): Unit = work(null, { val n = now(); n to sync.near().filter { id -> id != n.me && n.devices.none { it.id == id } }.sorted() }) { r ->
        val (n, near) = r.getOrElse { host.toast(it.message ?: "It didn't work."); return@work open() }
        val menu = GlassMenu(activity, "Add Device", "Devices on the same Wi-Fi with Syncthing on show up here by the start of their ID. This one's is ${n.me.take(7)}.", R.drawable.capy_thinking)
        val yes = "Now say yes on the other device."
        for (id in near) menu.row(id.take(7), n.asking[id] ?: "On This Wi-Fi") { connected(id, n.asking[id] ?: "Device ${id.take(7)}", yes) }
        menu.row("Type Its ID") {
            GlassAsk(activity, "The other device's ID", "Eight groups of letters and numbers.", "ABCDEFG-ABCDEFG-…") { typed ->
                work(null, { val id = sync.number(typed) ?: throw Syncthing.Sorry("That isn't a whole ID."); if (id == n.me) throw Syncthing.Sorry("That's this device's own ID."); id }) { x ->
                    x.onSuccess { connected(it, "Device ${it.take(7)}", yes) }.onFailure { host.toast(it.message ?: "It didn't work."); connect() }
                }
            }.show()
        }
        menu.row("Back") { open() }
        menu.open()
        // Someone else may ask first: that is on the page before this one.
        var asked = false
        follow(menu, near, { val new = now(); if (new.asking.keys != n.asking.keys) { asked = true; listOf("") } else sync.near().filter { id -> id != new.me && new.devices.none { it.id == id } }.sorted() }) { if (asked) open() else connect() }
    }

    private fun code(me: String): Unit = work(null, { SyncEngine.picture(activity, me) }) { r -> SyncCode(activity, me, r.getOrNull(), { host.toast("Copied.") }) { open() }.show() }

    /** Does it, and shows this folder's or device's page again as it is now. */
    private fun stay(job: () -> Unit, page: (Now) -> Unit): Unit = work(null, { job(); now() }) { r -> r.onSuccess(page).onFailure { host.toast(it.message ?: "It didn't work."); open() } }

    private fun device(d: Device, n: Now, at: Int = 0) {
        fun again(at: Int, job: () -> Unit) = stay(job) { new -> new.devices.firstOrNull { it.id == d.id }?.let { device(it, new, at) } ?: open() }
        val menu = GlassMenu(activity, d.name, "${n.say(d)}. Its ID starts with ${d.id.take(7)}.\n" + if (n.folders.isEmpty()) "Add a folder to share something with it." else "Which folders are shared with it?")
        n.folders.forEachIndexed { i, f -> (d.id in f.f.devices).let { has -> menu.row(f.f.name, if (has) "✓" else null) { again(i) { sync.share(f.f, d.id, !has) } } } }
        menu.row(if (d.paused) "Resume" else "Pause") { again(menu.at) { sync.change(d.id, org.json.JSONObject().put("paused", !d.paused)) } }
        menu.row("Rename") { GlassAsk(activity, "What is it called?", "Only you see it.", "Name", start = d.name) { t -> again(menu.at) { if (t.isNotBlank()) sync.call(d.id, t.trim().take(40)) } }.show() }
        menu.row("Remove") {
            GlassMenu(activity, "Remove ${d.name}?", "The files stay on both. They just stop syncing.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Remove") { act { sync.drop(d.id) } }.open()
        }
        menu.row("Back") { open() }.open(at)
    }

    private fun folder(f: Shared, n: Now, at: Int = 0) {
        fun again(at: Int, job: () -> Unit) = stay(job) { new -> new.folders.firstOrNull { it.f.id == f.f.id }?.let { folder(it, new, at) } ?: open() }
        val menu = GlassMenu(activity, f.f.name, listOfNotNull(f.trouble, app.mussi.fita.core.OwnSync.inside(f.f.path), "ID ${f.f.id}", if (n.devices.isEmpty()) "Add a device to share it with." else null).joinToString("\n"))
        n.devices.forEachIndexed { i, d -> (d.id in f.f.devices).let { has -> menu.row("Share with ${d.name}", if (has) "✓" else null) { again(i) { sync.share(f.f, d.id, !has) } } } }
        menu.row("Rescan Now") { again(menu.at) { if (f.f.paused) throw Syncthing.Sorry("It's paused."); sync.look(f.f) } }
        menu.row(if (f.f.paused) "Resume" else "Pause") { again(menu.at) { sync.change(f.f, org.json.JSONObject().put("paused", !f.f.paused)) } }
        menu.row("Type", TYPES.firstOrNull { it.first == f.f.type }?.second ?: f.f.type) { again(menu.at) { sync.change(f.f, org.json.JSONObject().put("type", next(TYPES, f.f.type))) } }
        menu.row("Old Versions", VERSIONS.firstOrNull { it.first == f.f.versions }?.second ?: f.f.versions) { again(menu.at) { sync.versions(f.f, next(VERSIONS, f.f.versions)) } }
        menu.row("Games Wait for It", if (SyncEngine.waits(activity, f.f)) "Yes" else "No") { again(menu.at) { SyncEngine.waits(activity, f.f, !SyncEngine.waits(activity, f.f)) } }
        menu.row("Rename") { GlassAsk(activity, "What is it called?", "", "Name", start = f.f.name) { t -> again(menu.at) { if (t.isNotBlank()) sync.change(f.f, org.json.JSONObject().put("label", t.trim())) } }.show() }
        menu.row("Remove") {
            GlassMenu(activity, "Stop syncing ${f.f.name}?", "Nothing is deleted, here or on your other devices.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Remove") { act { sync.drop(f.f) } }.open()
        }
        menu.row("Back") { open() }.open(at)
    }

    private companion object {
        val TYPES = listOf("sendreceive" to "Send & Receive", "sendonly" to "Send Only", "receiveonly" to "Receive Only")
        val VERSIONS = listOf("trashcan" to "Trash Can, 14 Days", "simple" to "Keep the Last 5", "staggered" to "Staggered", "" to "Off")
        val queue = Executors.newSingleThreadExecutor { Thread(it, "fita-sync-ask").apply { isDaemon = true } }!!
    }
}

/** This device's number, to be read by a phone, copied or typed. */
private class SyncCode(activity: Activity, number: String, picture: android.graphics.Bitmap?, copied: () -> Unit, private val gone: () -> Unit) : GlassDialog(activity) {
    private val copy = { activity.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Syncthing", number)); copied() }
    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        fun button(name: String, act: () -> Unit) = Glass.text(activity, 15f).apply { text = name; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setPadding(dp(16), dp(10), dp(16), dp(10)); isFocusable = false; setOnClickListener { act() } }
        setContentView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; background = Glass.panel(activity); setPadding(dp(22), dp(20), dp(22), dp(20))
            val side = (activity.resources.displayMetrics.heightPixels * .5f).toInt().coerceIn(dp(120), dp(230))
            if (picture != null) addView(ImageView(activity).apply { setImageDrawable(android.graphics.drawable.BitmapDrawable(resources, picture).apply { isFilterBitmap = false }); setBackgroundColor(Color.WHITE); setPadding(dp(4), dp(4), dp(4), dp(4)) }, LinearLayout.LayoutParams(side, side).apply { rightMargin = dp(20) })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Glass.text(activity, 18f, bold = true).apply { text = "This device's ID" })
                addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = "Read it with the Syncthing app on a phone, or type it on your other device."; setPadding(0, dp(4), 0, dp(10)) })
                addView(Glass.text(activity, 16f, Glass.MINT, bold = true).apply { text = number.split('-').chunked(2).joinToString("\n") { it.joinToString("-") }; typeface = android.graphics.Typeface.MONOSPACE; setLineSpacing(0f, 1.2f) })
                addView(LinearLayout(activity).apply { setPadding(0, dp(12), 0, 0); addView(button("A   Copy It", copy), LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }); addView(button("B   Back") { dismiss() }) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        window?.apply { setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); setDimAmount(.55f); addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); setGravity(Gravity.CENTER)
            setLayout(minOf(dp(560), activity.resources.displayMetrics.widthPixels * 94 / 100), -2) }
        setOnDismissListener { if (!activity.isDestroyed) gone() }
    }
    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) copy(); KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss(); else -> return false }
        return true
    }
}
