package app.mussi.fita

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.concurrent.Executors

/** Settings > Accounts and Saves > Saves > Syncthing: FITA's own, from turning it on to who gets which folder. */
class SyncRoom(private val activity: Activity, private val saves: Saves, private val host: Host) {
    interface Host {
        /** Shows that something takes a moment; null: it is done. */
        fun busy(what: String?)
        fun toast(what: String)
        /** Asks for a folder on this device; hears its path. */
        fun folder(then: (String) -> Unit)
        fun app()
        fun back()
    }

    private class Device(val id: String, val name: String, val here: Boolean, val done: Double)
    private class Shared(val f: Syncthing.Folder, val left: Long, val trouble: String?)
    private class Now(val me: String, val name: String, val devices: List<Device>, val folders: List<Shared>, val asking: Map<String, String>, val offers: List<Syncthing.Offer>) {
        fun name(device: String) = devices.firstOrNull { it.id == device }?.name ?: device.take(7)
        /** Drawn again only when this changes. */
        val looks get() = listOf(name) + devices.map { "${it.id}${it.name}${say(it)}" } + folders.map { "${it.f.id}${it.f.devices.size}${say(it)}" } + asking.keys + offers.map { it.id + it.device }
        fun say(d: Device) = if (!d.here) "Not Here Now" else if (d.done >= 99.995) "Up to Date" else "${d.done.toInt()}%"
        fun say(f: Shared) = f.trouble?.let { "Needs a Look" } ?: if (f.f.devices.size < 2) "Only Here" else if (f.left > 0) "${app.mussi.fita.core.SaveNames.size(f.left)} to come" else "Up to Date"
    }

    private val sync get() = SyncEngine.ask(activity)
    private fun now(): Now {
        val s = sync; val me = s.me(); val names = s.names(); val online = s.online()
        return Now(me, names[me] ?: "This device", names.filter { it.key != me }.map { (id, n) -> Device(id, n, id in online, if (id in online) s.done(id) else 0.0) },
            s.folders().map { Shared(it, s.need(it).left, s.trouble(it)) }, s.asking().filter { it.key !in names }, s.offers())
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
            // Its folders are only there once it has settled.
            return runCatching { now() }.getOrElse { if (tries > 0) { Thread.sleep(700); ready(tries - 1) } else throw it } }
        until = System.currentTimeMillis() + 25_000
        work("Asking Syncthing…", { ready(3) }) { r -> r.onSuccess { page(it, at) }.onFailure { host.toast(it.message ?: "It didn't work."); stuck(it.message ?: "It didn't work.") } }
    }
    private var until = 0L

    private fun offer() {
        val other = listOf("com.github.catfriend1.syncthingfork", "com.nutomic.syncthingandroid").any { runCatching { activity.packageManager.getApplicationInfo(it, 0).enabled }.getOrDefault(false) }
        GlassMenu(activity, "Syncthing", "It's inside FITA now. Your saves go straight from one of your devices to another, with no account and no other app." +
            if (other || saves.app) "\n\nYou have the Syncthing app too. If you turn this on, take your save folders out of the app first: two at once on the same folder get in each other's way." else "", R.drawable.capy_happy)
            .row("Turn It On") { SyncEngine.turn(activity, true); if (SyncEngine.allowed(activity)) open() else leave() }
            .row(if (saves.app) "Syncthing App" else "Use the Syncthing App Instead", if (saves.app) "Connected" else null) { host.app() }
            .row("Back") { host.back() }.open()
    }

    /** Set while Android's settings are open for it. */
    var waiting = false; private set
    private fun leave() {
        GlassMenu(activity, "One thing first", "To sync your save folders, FITA needs Android's leave to reach your files. It touches only the folders you choose.", R.drawable.capy_thinking)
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
        val menu = GlassMenu(activity, "Syncthing", if (n.devices.isEmpty()) "This is ${n.name}. Connect your other device and your saves go back and forth." else "This is ${n.name}, ${n.me.take(7)}.")
        for ((id, name) in n.asking) menu.row("$name Wants to Connect", id.take(7)) {
            GlassMenu(activity, "Connect with $name?", "Only if it's yours. Its code starts with ${id.take(7)}. It gets the saves in your save folders, and you get the ones there.", R.drawable.capy_excited)
                .row("Connect") { act("Connecting…") { SyncEngine.welcome(activity, id, name, saves.paths()) } }
                .row("No") { act { sync.refuse(id) } }.open()
        }
        for (o in n.offers) menu.row("${n.name(o.device)} Shares ${o.name}", "Choose") { where(o, n) }
        for (d in n.devices) menu.row(d.name, n.say(d)) { device(d, n) }
        menu.row("Connect a Device") { connect() }
        for (f in n.folders) menu.row(f.f.name, n.say(f)) { folder(f, n) }
        menu.row("Sync Another Folder") { host.folder { p -> act("Adding it…") { SyncEngine.take(activity, p) } } }
        menu.row("When It Syncs", if (SyncEngine.always(activity)) "Always" else "While You Use FITA") { SyncEngine.always(activity, !SyncEngine.always(activity)); SyncEngine.wake(activity); open(menu.at) }
        menu.row("Turn It Off") {
            GlassMenu(activity, "Turn Syncthing off?", "Your saves stay on every device. Turn it on again and your devices are still connected.", R.drawable.capy_thinking).row("Keep It On") { open() }.row("Turn It Off") { SyncEngine.turn(activity, false); host.back() }.open()
        }
        menu.row("Back") { host.back() }
        menu.open(at)
        follow(menu, n.looks, { now().looks }) { open2(it) }
    }
    /** The same page with what is new, without a word about waiting. */
    private fun open2(at: Int): Unit = work(null, { now() }) { r -> r.onSuccess { page(it, at) }.onFailure { open(at) } }

    private fun connect(): Unit = work(null, { val n = now(); n to sync.near().filter { id -> id != n.me && n.devices.none { it.id == id } }.sorted() }) { r ->
        val (n, near) = r.getOrElse { host.toast(it.message ?: "It didn't work."); return@work open() }
        val menu = GlassMenu(activity, "Connect a Device", "On your other device, open this same page in FITA. On the same Wi-Fi they find each other: look for its code here. This one's is ${n.me.take(7)}.\n\nA computer or phone with Syncthing works too.", R.drawable.capy_thinking)
        for (id in near) menu.row("Found ${id.take(7)}", "Connect") { act("Connecting…") { SyncEngine.welcome(activity, id, "Device ${id.take(7)}", saves.paths()); activity.runOnUiThread { host.toast("Now say yes on the other device.") } } }
        menu.row("Show This Device's Code") { code(n.me) }
        menu.row("Type the Other One's Code") {
            GlassAsk(activity, "The other device's code", "The long one: eight groups of letters and numbers. In a Syncthing app it's called the device ID.", "ABCDEFG-ABCDEFG-…") { typed ->
                act("Connecting…") {
                    val id = sync.number(typed) ?: throw Syncthing.Sorry("That isn't a whole code.")
                    if (id == n.me) throw Syncthing.Sorry("That's this device's own code.")
                    SyncEngine.welcome(activity, id, "Device ${id.take(7)}", saves.paths()); activity.runOnUiThread { host.toast("Now say yes on the other device.") }
                }
            }.show()
        }
        menu.row("Back") { open() }
        menu.open()
        // Someone else may ask first: that is on the page before this one.
        var asked = false
        follow(menu, near, { val new = now(); if (new.asking.keys != n.asking.keys) { asked = true; listOf("") } else sync.near().filter { id -> id != new.me && new.devices.none { it.id == id } }.sorted() }) { if (asked) open() else connect() }
    }

    private fun code(me: String): Unit = work(null, { SyncEngine.picture(activity, me) }) { r -> SyncCode(activity, me, r.getOrNull(), { host.toast("Copied.") }) { connect() }.show() }

    private fun device(d: Device, n: Now) {
        val menu = GlassMenu(activity, d.name, "Which folders go to it? Its code starts with ${d.id.take(7)}.")
        for (f in n.folders) (d.id in f.f.devices).let { has -> menu.row(f.f.name, if (has) "✓" else null) { act { sync.share(f.f, d.id, !has) } } }
        menu.row("Name It") { GlassAsk(activity, "What is it called?", "Only you see it.", "Name", start = d.name) { t -> if (t.isNotBlank()) act { sync.call(d.id, t.trim().take(40)) } else open() }.show() }
        menu.row("Disconnect It") {
            GlassMenu(activity, "Disconnect ${d.name}?", "The saves stay on both. They just stop going back and forth.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Disconnect") { act { sync.drop(d.id) } }.open()
        }
        menu.row("Back") { open() }.open()
    }

    private fun folder(f: Shared, n: Now) {
        val menu = GlassMenu(activity, f.f.name, listOfNotNull(f.trouble, f.f.path.replace("/storage/emulated/0/", ""), if (n.devices.isEmpty()) "Connect a device to share it." else "Which devices get it?").joinToString("\n"))
        for (d in n.devices) (d.id in f.f.devices).let { has -> menu.row(d.name, if (has) "✓" else null) { act { sync.share(f.f, d.id, !has) } } }
        menu.row("Stop Syncing It") {
            GlassMenu(activity, "Stop syncing ${f.f.name}?", "Nothing is deleted, here or on your other devices.", R.drawable.capy_thinking).row("Keep It") { open() }.row("Stop") { act { SyncEngine.stop(activity, f.f) } }.open()
        }
        menu.row("Back") { open() }.open()
    }

    private fun where(o: Syncthing.Offer, n: Now) {
        val menu = GlassMenu(activity, "Where does ${o.name} go?", "${n.name(o.device)} shares it. Choose the folder that has the same saves on this device. The newest of each save wins, and the other is kept.", R.drawable.capy_thinking)
        for (p in saves.paths()) menu.row(app.mussi.fita.core.OwnSync.label(p)) { act("Adding it…") { SyncEngine.accept(activity, o, p) } }
        menu.row("Another Folder") { host.folder { p -> act("Adding it…") { SyncEngine.accept(activity, o, p) } } }
        menu.row("I Don't Want It") { act { sync.refuse(o) } }
        menu.row("Back") { open() }.open()
    }

    private companion object { val queue = Executors.newSingleThreadExecutor { Thread(it, "fita-sync-ask").apply { isDaemon = true } }!! }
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
                addView(Glass.text(activity, 18f, bold = true).apply { text = "This device's code" })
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
