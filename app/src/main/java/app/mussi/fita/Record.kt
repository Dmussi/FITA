package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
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
    private fun about(id: Int) = context?.getSystemService(DisplayManager::class.java)?.getDisplay(id)?.let {
        ": ${it.mode.physicalWidth}x${it.mode.physicalHeight} at ${it.refreshRate.toInt()} Hz, turned ${it.rotation * 90}, state ${it.state}"
    }.orEmpty()

    /** Main thread, like all here. A game is about to start. */
    fun start(c: Context, what: String) {
        end()
        context = c.applicationContext; lines = 0; last = ""
        runCatching { file(c).delete() }
        note(what)
        c.applicationContext.getSystemService(DisplayManager::class.java).registerDisplayListener(displays, Handler(Looper.getMainLooper()))
    }

    fun note(what: String) {
        val c = context ?: return
        if (what == last || lines >= MOST) return
        last = what; lines++
        runCatching { file(c).appendText("${LocalTime.now().format(clock)}  $what\n") }
    }

    /** The player is back at the shelf for good. */
    fun end() { context?.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displays); context = null }

    fun read(c: Context): String? = runCatching { file(c).readText().trim() }.getOrNull()?.ifEmpty { null }
}
