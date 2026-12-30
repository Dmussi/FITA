package app.mussi.fita

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import java.io.File

/**
 * GammaOS Nano: a home and emulators of its own, beside Android and not in it.
 * They draw straight to the panels. Nano's home starts one by writing which
 * game into a file and setting a property; the system then puts the home away,
 * and starts it again when the game is over. FITA does the same, and only
 * where the system lets it: elsewhere none of this is offered.
 */
object Nano {
    /** One of Nano's emulators: its name in the system, and the file it reads the game from. */
    internal enum class Kind(val tag: String, val file: String, val title: String) {
        MELONDS("melonds_nano", "nano_melonds_nano_rom.txt", "melonDS"), DRASTIC("drastic_nano", "nano_drastic_nano_rom.txt", "DraStic"),
        AZAHAR("azahar_nano", "nano_azahar_nano_rom.txt", "Azahar"), RETROARCH("retroarch_nano", "nano_retroarch_nano.txt", "RetroArch");
        val service get() = tag.replace('_', '-')
        val at get() = File("/data/system", file)
        /** It is there, and the system lets an app say which game. */
        val ready get() = runCatching { File("/system/bin/$service").exists() && at.canWrite() }.getOrDefault(false)
    }

    private fun run(vararg c: String): String? = runCatching {
        val p = ProcessBuilder(*c).redirectErrorStream(true).start(); val said = p.inputStream.bufferedReader().readText().trim(); if (p.waitFor() == 0) said else null
    }.getOrNull()
    internal fun get(name: String) = run("getprop", name).orEmpty()
    internal fun set(name: String, value: String): Boolean = (run("setprop", name, value) != null).also { ok -> Handler(Looper.getMainLooper()).post { Record.note("Nano: $name = $value${if (ok) "" else ", refused"}") } }

    /** For what changes with a finger: nothing is written down. */
    internal fun quietly(name: String, value: String) { run("setprop", name, value) }

    /** Nano's home is what this device started with, not Android's. */
    val here: Boolean by lazy { File("/system/bin/gammaos-nano").exists() && get("ro.gammaos.nano.available") == "true" && get("sys.gammaos.minimal_boot") == "1" }

    internal fun kinds(system: String): List<Kind> = if (!here) emptyList() else when (system) { "nds" -> listOf(Kind.MELONDS, Kind.DRASTIC); "3ds" -> listOf(Kind.AZAHAR); else -> emptyList() }.filter { it.ready }
    internal val retroArch get() = here && Kind.RETROARCH.ready

    /** The same file as those see it who aren't apps. */
    internal fun outside(path: String) = when {
        path.startsWith("/storage/emulated/") -> "/data/media/" + path.removePrefix("/storage/emulated/")
        path.startsWith("/storage/") -> "/mnt/media_rw/" + path.removePrefix("/storage/")
        else -> path
    }

    private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
    /** Whether FITA takes the screen back when a game is over, or Nano's home stays. */
    fun comesBack(c: Context) = prefs(c).getBoolean("nano back", true)
    fun comesBack(c: Context, on: Boolean) = prefs(c).edit().putBoolean("nano back", on).putBoolean("nano seen", false).apply()
    /** The player saw FITA after a game: it works on this device. */
    fun seen(c: Context) = prefs(c).getBoolean("nano seen", false)
    fun seen(c: Context, yes: Boolean) = prefs(c).edit().putBoolean("nano seen", yes).putBoolean("nano back", yes).apply()

    internal fun play(from: Activity, kind: Kind, game: Game, core: String?) {
        val path = outside(game.path!!)
        // As Nano's home writes them: the 3DS with the title, RetroArch with its core before and the system after.
        val says = when (kind) { Kind.AZAHAR -> "$path\n${game.title}"; Kind.RETROARCH -> "$core\n$path\n${game.system.name}\n"; else -> path }
        from.startActivity(Intent(from, NanoActivity::class.java).putExtra("kind", kind.name).putExtra("says", says))
        @Suppress("DEPRECATION") from.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    /** An Android emulator was left: Nano may raise its home over FITA, as it does when the last app is closed. */
    fun hush() {
        kotlin.concurrent.thread(isDaemon = true, name = "fita-nano-hush") {
            for (n in 1..12) { Thread.sleep(250); if (get("sys.gammaos.nano.overlay_wallpaper") == "1") { set("sys.gammaos.nano.show_overlay", "0"); set("sys.gammaos.nano.overlay_wallpaper", "0"); return@thread } }
        }
    }

    internal fun wait(ms: Long, going: () -> Boolean = { true }, until: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (going()) { if (until()) return true; if (SystemClock.elapsedRealtime() > end) return false; Thread.sleep(150) }
        return false
    }

    /** The screen goes from Nano's home to FITA, step by step as when Nano opens an app. Not on the main thread. */
    internal fun take(c: Context, before: () -> Unit) {
        set("sys.gammaos.nano.launch_app", c.packageName)
        set("sys.gammaos.nano.show_overlay", "0"); set("sys.gammaos.nano.overlay_wallpaper", "0")
        set("ctl.stop", "gammaos-nano")
        wait(3000) { get("init.svc.gammaos-nano") != "running" }
        set("sys.gammaos.nano.drm_active", "0")
        set("sys.gammaos.nano.app_launched", "1")
        // The system may bring FITA forward before this is over.
        before()
        set("service.bootanim.nano_retroarch", "0"); set("service.bootanim.nano_retroarch", "1")
    }

    /** Whether FITA comes up by itself when the device starts, in the place of Nano's home. */
    fun starts(c: Context) = prefs(c).getBoolean("nano start", false)
    fun starts(c: Context, on: Boolean) = prefs(c).edit().putBoolean("nano start", on).putBoolean("nano start seen", false).commit()
    /** FITA took the screen as the device started. Kept on the device: the system may end FITA in between, and it is then to know. */
    private fun taken(c: Context) = prefs(c).edit().putLong("nano taken", System.currentTimeMillis()).commit()
    /** Whether that was just now. Asked once. */
    fun started(c: Context): Boolean { val at = prefs(c).getLong("nano taken", 0); if (at == 0L) return false; prefs(c).edit().remove("nano taken").apply(); return System.currentTimeMillis() - at in 0..90_000 }
    fun startSeen(c: Context) = prefs(c).getBoolean("nano start seen", false)
    fun startSeen(c: Context, yes: Boolean) = prefs(c).edit().putBoolean("nano start seen", yes).putBoolean("nano start", yes).apply()

    private val begun = java.util.concurrent.atomic.AtomicBoolean()

    /** FITA was woken, [by] whom. Nano's small Android doesn't tell apps that the device has started, but it does call those that read notifications. */
    internal fun woken(c: Context, by: String, over: () -> Unit = {}) {
        val app = c.applicationContext
        // Only as the device starts, and once.
        if (!starts(app) || SystemClock.elapsedRealtime() > 240_000 || !begun.compareAndSet(false, true)) return over()
        android.util.Log.i("FITA", "Nano: woken by $by")
        kotlin.concurrent.thread(isDaemon = true, name = "fita-nano-start") { try { begin(app, by) } catch (e: Exception) { android.util.Log.w("FITA", "Nano", e) } finally { over() } }
    }
    /** What FITA still needs for it: to be woken, and to open itself without having been touched. */
    fun able(c: Context) = wakes(c) && android.provider.Settings.canDrawOverlays(c)
    fun wakes(c: Context) = android.provider.Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { it.startsWith(c.packageName + "/") }

    /** The device is up. Nano's home has it until it is through with its own start. */
    private fun begin(c: Context, by: String) {
        if (!here) return
        Handler(Looper.getMainLooper()).post { Record.start(c, "GammaOS Nano has started, FITA is to be its home, woken by $by") }
        if (!wait(60_000) { get("sys.gammaos.nano.alive") == "1" && get("sys.gammaos.nano.triggers_on") == "1" }) return
        // The games are on a card the system only now lets apps see.
        wait(10_000) { get("sys.gammaos.nano.ext_storage_ready") == "1" }
        Thread.sleep(700)
        // Not over a game that was resumed, an app the player already opened, or an update.
        fun idle() = get("init.svc.gammaos-nano") == "running" && get("sys.gammaos.nano.native_session") != "1" && get("sys.gammaos.nano.app_launched") != "1" && get("sys.gammaos.nano.ota_busy") != "1"
        if (!idle()) { android.util.Log.i("FITA", "Nano: busy, FITA stays away"); Handler(Looper.getMainLooper()).post { Record.note("Nano is busy: FITA stays away") }; return }
        android.util.Log.i("FITA", "Nano: FITA takes the screen")
        taken(c); take(c) {}
        // The system now expects an app, but starts none itself. When it finds none after five seconds Nano's home is back.
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        for (n in 1..8) {
            runCatching { c.startActivity(open) }.onFailure { android.util.Log.w("FITA", "Nano: couldn't open FITA", it) }
            if (wait(500) { Store.front != null }) { android.util.Log.i("FITA", "Nano: FITA is shown, asked $n times"); return }
        }
        android.util.Log.i("FITA", "Nano: FITA wasn't shown")
    }

    /**
     * To Nano's home. Since the first app was opened it waits, hidden, over
     * Android: it is shown and FITA closes, as with any app the player leaves.
     * Starting the one from before that again would leave both without a picture.
     */
    fun home(from: Activity) {
        kotlin.concurrent.thread(isDaemon = true, name = "fita-nano-home") {
            if (get("init.svc.gammaos-nano-overlay") == "running") { set("sys.gammaos.nano.overlay_wallpaper", "1"); set("sys.gammaos.nano.show_overlay", "0"); set("sys.gammaos.nano.show_overlay", "1") }
            else set("sys.gammaos.nano.restart", "1")
            Handler(Looper.getMainLooper()).post { if (!from.isDestroyed) from.finishAndRemoveTask() }
        }
    }
}

/** Black, and waits: in front of it Nano's emulator has the screen. When that is over FITA comes back as from any other game. */
class NanoActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gone = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(Glass.text(this, 17f).apply { text = "Starting…"; gravity = Gravity.CENTER; setBackgroundColor(Color.BLACK) })
        // Android made this anew: the game it was for is over.
        if (state != null) { finish(); return }
        val kind = Nano.Kind.valueOf(intent.getStringExtra("kind")!!); val says = intent.getStringExtra("says")!!
        kotlin.concurrent.thread(isDaemon = true, name = "fita-nano") { val problem = runCatching { whole(kind, says) }.getOrElse { it.message ?: "Nano's emulator didn't start." }; main.post { done(problem) } }
    }

    private fun wait(ms: Long, until: () -> Boolean) = Nano.wait(ms, { !gone }, until)

    /** From here to the end of the game. What went wrong, or null. */
    private fun whole(kind: Nano.Kind, says: String): String? {
        // The shelf goes to sleep first.
        Thread.sleep(450)
        kind.at.writeText(says)
        val svc = "init.svc.${kind.service}"
        // Else Nano's own overlay comes over FITA at the end as if it had died.
        if (Nano.comesBack(this)) Nano.set("sys.gammaos.nano.overlay_ran", "0")
        if (!Nano.set("sys.gammaos.${kind.tag}.start", "1")) return "GammaOS doesn't let FITA start Nano's emulators."
        if (!wait(8000) { Nano.get(svc) == "running" }) return "Nano's ${kind.title} didn't start."
        Record.also { main.post { it.note("Nano's ${kind.title} runs") } }
        while (!gone && Nano.get(svc) == "running") Thread.sleep(500)
        main.post { Record.note("Nano's ${kind.title} is over") }
        if (gone || !Nano.comesBack(this)) return null
        // The system starts Nano's home again. FITA asks for the screen the way Nano gives it to an app.
        wait(4000) { Nano.get("init.svc.gammaos-nano") == "running" && Nano.get("sys.gammaos.nano.native_session") != "1" }
        Nano.take(this) { ended = true }
        return null
    }

    private fun done(problem: String?) {
        if (isDestroyed || isFinishing) return
        if (problem != null) { toldTo = problem; if (Nano.get("init.svc.gammaos-nano") == "running") Record.note("Nano's home is up") }
        finish(); @Suppress("DEPRECATION") overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    // What the player presses is for the game.
    override fun dispatchKeyEvent(e: KeyEvent) = e.keyCode != KeyEvent.KEYCODE_VOLUME_UP && e.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN || super.dispatchKeyEvent(e)
    override fun dispatchTouchEvent(e: MotionEvent) = true
    override fun dispatchGenericMotionEvent(e: MotionEvent) = true
    override fun onDestroy() { gone = true; super.onDestroy() }

    companion object {
        /** For FITA when it is back: what to tell the player, and that a game was over. */
        var toldTo: String? = null
        @Volatile var ended = false
    }
}

/** The device started. */
class NanoStart : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED || !Nano.starts(c)) return
        val on = goAsync(); Nano.woken(c, "the start") { on.finish() }
    }
}
