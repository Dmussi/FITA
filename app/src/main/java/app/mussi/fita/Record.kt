package app.mussi.fita

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * What FITA itself did while the last game was on, with the time. When FITA
 * is seen over a game for a moment, this says whether Android called it to the
 * front, moved its second screen or changed a display. It stays on the device.
 */
@SuppressLint("StaticFieldLeak") // Only ever the application's own context.
object Record {
    private const val MOST = 150
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private var context: Context? = null
    private var lines = 0
    private var last = ""
    private fun file(c: Context) = File(c.filesDir, "last-game.txt")

    private val displays = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = note("Screen $id came" + about(id))
        override fun onDisplayRemoved(id: Int) = note("Screen $id went away")
        override fun onDisplayChanged(id: Int) = note("Screen $id changed" + about(id))
    }
    /** Some emulators are closed and made anew by Android at each of these. */
    private val device = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(to: Configuration) {
            val what = to.diff(was); was = Configuration(to)
            val names = KINDS.filter { (bit, _) -> what and bit != 0 }.map { it.second }
            if (what != 0) note("Android changed: " + names.joinToString().ifEmpty { "something else (0x${Integer.toHexString(what)})" })
        }
        @Deprecated("Android's own") override fun onLowMemory() {}
        override fun onTrimMemory(level: Int) { if (level in 5..15) note("The device is short of memory ($level)") }
    }
    private var was = Configuration()
    private val KINDS = listOf(ActivityInfo.CONFIG_KEYBOARD to "keyboard or controller", ActivityInfo.CONFIG_KEYBOARD_HIDDEN to "keyboard or controller there or gone", ActivityInfo.CONFIG_NAVIGATION to "buttons for moving",
        ActivityInfo.CONFIG_TOUCHSCREEN to "touch screen", ActivityInfo.CONFIG_ORIENTATION to "turned", ActivityInfo.CONFIG_SCREEN_SIZE to "screen size", ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE to "smallest screen size",
        ActivityInfo.CONFIG_SCREEN_LAYOUT to "screen layout", ActivityInfo.CONFIG_DENSITY to "density", ActivityInfo.CONFIG_UI_MODE to "dark mode or dock", ActivityInfo.CONFIG_COLOR_MODE to "colors of the screen",
        ActivityInfo.CONFIG_FONT_SCALE to "text size", ActivityInfo.CONFIG_LOCALE to "language", ActivityInfo.CONFIG_MCC to "network", ActivityInfo.CONFIG_MNC to "network")

    private fun about(id: Int) = context?.getSystemService(DisplayManager::class.java)?.getDisplay(id)?.let {
        ": ${it.mode.physicalWidth}x${it.mode.physicalHeight} at ${it.refreshRate.toInt()} Hz, turned ${it.rotation * 90}, state ${it.state}"
    }.orEmpty()

    /** Main thread, like all here. A game is about to start. */
    fun start(c: Context, what: String) {
        end()
        context = c.applicationContext; lines = 0; last = ""
        runCatching { file(c).delete() }
        note(what)
        was = Configuration(c.applicationContext.resources.configuration)
        c.applicationContext.registerComponentCallbacks(device)
        c.applicationContext.getSystemService(DisplayManager::class.java).registerDisplayListener(displays, Handler(Looper.getMainLooper()))
    }

    fun note(what: String) {
        val c = context ?: return
        if (what == last || lines >= MOST) return
        last = what; lines++
        runCatching { file(c).appendText("${LocalTime.now().format(clock)}  $what\n") }
    }

    /** The player is back at the shelf for good. */
    fun end() { context?.unregisterComponentCallbacks(device); context?.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displays); context = null }

    fun read(c: Context): String? = runCatching { file(c).readText().trim() }.getOrNull()?.ifEmpty { null }
}
