package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.NativeActivity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.InputDevice
import android.view.View
import android.view.WindowManager
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * FITA's own player: RetroArch's engine in FITA (tools/retroarch/build.sh), with
 * the cores from RetroArch's own place, each one fetched when it's first played.
 * Saves, states and each core's settings lie where RetroArch's own app has them.
 */
object Player {
    private const val CORES = "https://buildbot.libretro.com/nightly/android/latest/"
    private val abi get() = Build.SUPPORTED_ABIS.firstOrNull()
    private fun home(c: Context) = File(c.filesDir, "player")
    private fun core(c: Context, core: String) = File(home(c), "cores/${core}_libretro_android.so")

    /** Only where the engine was built for this device. */
    fun here(c: Context) = (abi == "arm64-v8a" || abi == "x86_64") && File(c.applicationInfo.nativeLibraryDir, "libretroarch-activity.so").isFile
    fun has(c: Context, core: String) = core(c, core).isFile

    /** Gets the core when it isn't here yet. Not on the main thread. */
    fun fetch(c: Context, core: String) {
        val to = core(c, core); if (to.isFile) return
        to.parentFile!!.mkdirs()
        val part = File.createTempFile("part", null, to.parentFile)
        try {
            ZipInputStream(Store.bytes("$CORES$abi/${to.name}.zip", 160 shl 20).inputStream()).use { zip ->
                generateSequence { zip.nextEntry }.firstOrNull { it.name.substringAfterLast('/') == to.name } ?: error("This emulator can't be had right now.")
                part.outputStream().use { zip.copyTo(it) }
            }
            check(part.renameTo(to)) { "FITA has no room for this emulator." }
        } finally { part.delete() }
    }

    /** What RetroArch knows about controllers and cores, once for each FITA. Not on the main thread. */
    @Suppress("DEPRECATION")
    private fun now(c: Context) = "${c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime}"
    fun unpacked(c: Context) = File(home(c), "made").let { it.isFile && it.readText() == now(c) }
    fun unpack(c: Context) {
        val home = home(c); val mark = File(home, "made"); val now = now(c)
        if (unpacked(c)) return
        ZipInputStream(c.assets.open("player/pack.zip")).use { zip ->
            for (e in generateSequence { zip.nextEntry }) {
                val f = File(home, e.name)
                check(f.canonicalPath.startsWith(home.canonicalPath + "/") || e.isDirectory)
                if (e.isDirectory) f.mkdirs() else { f.parentFile!!.mkdirs(); f.outputStream().use { zip.copyTo(it) } }
            }
        }
        mark.writeText(now)
    }

    private fun settings(c: Context): File {
        val f = File(c.getExternalFilesDir(null) ?: home(c), "player.cfg")
        // The first time. After that they are the player's, but for what FITA needs to talk with it.
        val old = if (f.isFile) f.readLines() else listOf(
            "menu_driver = \"ozone\"", "input_menu_toggle_gamepad_combo = \"4\"", "input_overlay_enable = \"false\"",
            "config_save_on_exit = \"true\"",
            // What a game saved is written soon, also when the game is never quit.
            "autosave_interval = \"10\"", "video_driver = \"${if (Bars(c).driver == app.mussi.fita.core.Mirror.Driver.VULKAN) "vulkan" else "gl"}\"",
            "notification_show_autoconfig = \"false\"", "notification_show_config_override_load = \"false\"", "notification_show_remap_load = \"false\"")
        val mine = mapOf("network_cmd_enable" to "true", "network_cmd_port" to "$PORT",
            // The second screen can be touched, and the game goes on.
            "pause_nonactive" to "false",
            // The pictures of the save states on FITA's page.
            "savestate_thumbnail_enable" to "true")
        val next = old.filter { it.substringBefore('=').trim() !in mine } + mine.map { (k, v) -> "$k = \"$v\"" }
        if (next != old) { f.parentFile!!.mkdirs(); f.writeText(next.joinToString("\n", postfix = "\n")) }
        return f
    }

    private fun setting(c: Context, key: String) = settings(c).readLines().firstOrNull { it.substringBefore('=').trim() == key }?.substringAfter('=')?.trim()?.trim('"')
    /** What draws its games, where a core has nothing of its own. */
    fun driver(c: Context): String? = setting(c, "video_driver")
    /** Where it looks for each core's settings and shader: in RetroArch's folder, unless the player moved it. */
    fun config(c: Context): String = setting(c, "rgui_config_directory")?.takeIf { it.startsWith("/") } ?: "/storage/emulated/0/RetroArch/config"

    /**
     * All discs of a game in one list, so they can be changed while it is played. It is called as
     * the first disc and lies in a folder called as the game's: RetroArch names saves by both.
     * Null when there is one disc, or saves lie beside the games and would lie beside this list.
     */
    fun discs(c: Context, game: Game): String? {
        if (game.discs.size < 2 || game.file.endsWith(".m3u", true)) return null
        val paths = game.discs.map { it.path ?: return null }; val own = game.path ?: return null
        if (settings(c).readLines().any { it.startsWith("save") && "s_in_content_dir" in it && "true" in it }) return null
        val f = File(home(c), "discs/${File(own).parentFile?.name ?: game.system.id}/${File(own).nameWithoutExtension}.m3u")
        val text = paths.joinToString("\n", postfix = "\n")
        f.parentFile!!.mkdirs(); if (!f.isFile || f.readText() != text) f.writeText(text)
        return f.path
    }

    /** Its own, so that a RetroArch beside FITA isn't in the way. */
    const val PORT = 55377

    /** Start and Select open FITA's panel over the game that starts next. */
    var panel = false

    fun play(from: Activity, core: String, path: String) {
        // RetroArch can only be started once in a process: one that is still there has to go.
        val am = from.getSystemService(ActivityManager::class.java)
        am.runningAppProcesses.orEmpty().filter { it.processName == "${from.packageName}:player" }.forEach { Process.killProcess(it.pid) }
        val home = home(from)
        from.startActivity(Intent(from, PlayerActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            putExtra("ROM", path); putExtra("LIBRETRO", core(from, core).path); putExtra("CONFIGFILE", settings(from).path); putExtra("PANEL", panel)
            putExtra("DATADIR", home.path); putExtra("SDCARD", "/storage/emulated/0"); putExtra("EXTERNAL", (from.getExternalFilesDir(null) ?: home).path)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        })
    }
}

/**
 * The screen RetroArch draws on, in a process of its own: when a game breaks, or
 * ends as RetroArch ends, FITA goes on. Its engine calls these by their names.
 */
@Suppress("unused", "UNUSED_PARAMETER", "DEPRECATION")
@SuppressLint("MissingPermission")
class PlayerActivity : NativeActivity() {
    override fun onCreate(state: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        super.onCreate(state)
    }
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    /** From its engine, when Start and Select are pressed. False: its own menu opens. */
    fun openPanel(): Boolean {
        if (!intent.getBooleanExtra("PANEL", false)) return false
        runOnUiThread { startActivity(Intent(this, PanelActivity::class.java)) }
        return true
    }
    fun onRetroArchExit() = finish()
    fun isAndroidTV() = false
    fun isPlayStoreBuild() = false
    fun getUserLanguageString(): String = Locale.getDefault().let { if (it.country.isEmpty()) it.language.ifEmpty { "en" } else "${it.language}_${it.country}" }

    private fun battery() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    fun getBatteryLevel(): Int = battery()?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: 0
    /** RetroArch's numbers: 1 no battery, 2 charging, 3 full, 4 on battery. */
    fun getPowerstate(): Int = battery()?.let { when {
        it.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL -> 3
        it.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING -> 2
        !it.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false) -> 1
        else -> 4
    } } ?: 0

    fun setSustainedPerformanceMode(on: Boolean) { if (getSystemService(PowerManager::class.java).isSustainedPerformanceModeSupported) runOnUiThread { window.setSustainedPerformanceMode(on) } }

    /** Quarter turns from how the device is held by nature. */
    fun setScreenOrientation(turns: Int) = runOnUiThread {
        val r = windowManager.defaultDisplay.rotation
        val wide = (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) == (r % 2 == 0)
        val all = if (wide) intArrayOf(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            else intArrayOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE)
        requestedOrientation = all.getOrElse(turns) { ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    /** -1 is the device itself, else a controller. */
    fun doVibrate(id: Int, effect: Int, strength: Int, once: Int) {
        val v = (if (id == -1) getSystemService(Vibrator::class.java) else InputDevice.getDevice(id)?.vibrator) ?: return
        runCatching { if (strength <= 0) v.cancel() else v.vibrate(VibrationEffect.createOneShot(if (once > 0) 16L else 1000L, strength.coerceIn(1, 255))) }
    }
    fun doHapticFeedback(effect: Int) = runOnUiThread { window.decorView.performHapticFeedback(effect) }

    // FITA brings the cores, and shows the folders itself.
    fun getAvailableCores(): Array<String> = emptyArray()
    fun getInstalledCores(): Array<String> = emptyArray()
    fun downloadCore(name: String) {}
    fun deleteCore(name: String) {}
    fun getVolumeCount() = 0
    fun getVolumePath(n: String) = ""
    fun inputGrabMouse(on: Boolean) = runOnUiThread { if (on) window.decorView.requestPointerCapture() else window.decorView.releasePointerCapture() }
    fun isScreenReaderEnabled() = false
    fun accessibilitySpeak(words: String) {}

    companion object { init { System.loadLibrary("retroarch-activity") } }
}
