package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.IBinder
import android.os.Parcel
import android.view.Display
import kotlin.math.roundToInt

/**
 * The lower screen's own light and sound on Retroid's and AYN's devices with two screens.
 * Their system lets an app change neither, but has a service that does it for the maker's own sliders. FITA asks it for these two things only.
 * Not on the main thread.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Below {
    private const val SOUND = "secondary_screen_volume_level"; private const val MOST = 15
    private const val PANEL = "/sys/class/backlight/panel1-backlight"
    private val number = Regex("[0-9]+")

    private val service: IBinder? by lazy { runCatching { Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "PServerBinder") as? IBinder }.getOrNull() }

    @Synchronized private fun ask(command: String): String? {
        val to = service ?: return null
        val said = Parcel.obtain(); val heard = Parcel.obtain()
        return try { said.writeStringArray(arrayOf(command, "0")); if (to.transact(0, said, heard, 0)) heard.createByteArray()?.toString(Charsets.UTF_8)?.trim().orEmpty() else null } catch (_: Exception) { null } finally { said.recycle(); heard.recycle() }
    }

    /** The upper screen is the device's first. */
    private fun screen(c: Context) = c.getSystemService(DisplayManager::class.java).displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.flags and Display.FLAG_PRIVATE == 0 }?.displayId

    private var known: Boolean? = null
    /** Two screens, and a service that answers. Found out once. */
    fun here(c: Context): Boolean = known ?: run {
        if (service == null || screen(c) == null) false
        else (panel() != null).also { Record.note("The lower screen's own light and sound: " + if (it) "here" else "the device's service didn't answer") }
    }.also { known = it }

    private fun panel(): Pair<Int, Int>? = ask("echo \$(cat $PANEL/brightness) \$(cat $PANEL/max_brightness)")?.let { number.findAll(it).map { n -> n.value.toInt() }.toList() }?.takeIf { it.size == 2 && it[1] > 0 }?.let { it[0] to it[1] }

    /** What was wished for, and how that looked on the panel: not every panel's steps are even. */
    private var wished: Float? = null; private var looked: Int? = null
    fun light(): Float? {
        val (now, most) = panel() ?: return null
        val w = wished
        if (w != null) { if (looked == null) looked = now; if (looked == now) return w; wished = null }
        return now / most.toFloat()
    }
    /** The system's display service knows each screen apart, but only listens to the system: [Light] tells it. */
    fun light(context: Context, to: Float) {
        val id = screen(context) ?: return
        val v = (to.coerceIn(.01f, 1f) * 1000).roundToInt()
        ask("CLASSPATH=${context.applicationInfo.sourceDir} app_process / ${Light::class.java.name} $id $v"); wished = v / 1000f; looked = null
    }

    fun sound(): Float = (ask("settings get system $SOUND")?.toIntOrNull() ?: 7).coerceIn(0, MOST) / MOST.toFloat()
    fun sound(context: Context, to: Float) {
        ask("settings put system $SOUND ${(to.coerceIn(0f, 1f) * MOST).roundToInt()}")
        // The system looks at it when its own volume is set.
        val audio = context.getSystemService(AudioManager::class.java)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamVolume(AudioManager.STREAM_MUSIC), 0) }
    }
}

/** A little program of its own, started by the device's service: a screen's number, and its light in thousandths. */
@SuppressLint("PrivateApi")
object Light {
    @JvmStatic fun main(args: Array<String>) {
        val screens = Class.forName("android.hardware.display.DisplayManagerGlobal")
        screens.getMethod("setBrightness", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType).invoke(screens.getMethod("getInstance").invoke(null), args[0].toInt(), args[1].toInt() / 1000f)
        println("done")
    }
}
