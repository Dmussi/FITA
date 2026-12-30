package app.mussi.fita

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** What the device tells about itself, as far as it lets an app read it. Not on the main thread. */
private object Vitals {
    private fun read(path: String) = runCatching { File(path).readText().trim() }.getOrNull()
    /** The sensor for [names], the first that is there and answers sensibly. */
    private fun sensor(vararg names: String): String? {
        val all = (0 until 120).mapNotNull { n -> read("/sys/class/thermal/thermal_zone$n/type")?.let { it.lowercase() to "/sys/class/thermal/thermal_zone$n/temp" } }
        for (name in names) all.firstOrNull { it.first.startsWith(name) && degrees(it.second) != null }?.let { return it.second }
        return null
    }
    private fun degrees(path: String?): Int? = path?.let(::read)?.toIntOrNull()?.let { if (it > 1000) it / 1000 else it }?.takeIf { it in 5..130 }
    private val cpuAt by lazy { sensor("soc", "cpuss", "cpu", "apss", "mtktscpu", "tsens") }
    private val gpuAt by lazy { sensor("gpu") }
    val cpu get() = degrees(cpuAt)
    val gpu get() = degrees(gpuAt)
    /** The fastest core now, in MHz. */
    val clock get() = (0 until 16).mapNotNull { read("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq")?.toIntOrNull() }.maxOrNull()?.div(1000)

    // GammaOS's own switches. Its names and values are in its public source.
    const val POWER = "persist.gammaos.performance_mode"; const val FAN = "persist.gammaos.fan_mode"
    val powers = listOf("stock" to "Normal", "powersave" to "Power Saving", "max" to "Maximum")
    val fans = listOf("auto" to "Auto", "cool" to "Cool", "max" to "Maximum", "off" to "Off")
    val gamma: Boolean by lazy { Nano.get("ro.gammaos.nano.available") == "true" || Nano.get(POWER).isNotEmpty() }
    val hasFan: Boolean by lazy { gamma && (Nano.get(FAN).isNotEmpty() || Nano.get("persist.gammaos.nano.cc.fantile").let { it == "1" || it == "true" }) }

    // One of two panels can have a brightness of its own there. It is told in that panel's own steps.
    private const val SPLIT = "persist.gammaos.multidisplay.split_brightness"; private const val OTHER = "sys.gammaos.multidisplay.split_brightness.d1.override"; private const val KEPT = "persist.gammaos.multidisplay.split_brightness.d1.last"
    val split: Boolean by lazy { gamma && Nano.get(SPLIT).let { it == "1" || it == "true" } }
    val otherIsTop: Boolean by lazy { Nano.get("persist.gammaos.nano.cc.d1_is_top").let { it.isEmpty() || it == "1" || it == "true" } }
    private val steps: Int by lazy { read("/sys/class/backlight/" + Nano.get("persist.gammaos.nano.cc.bl_" + if (otherIsTop) "top" else "bottom").ifEmpty { if (otherIsTop) "backlight1" else "backlight" } + "/max_brightness")?.toIntOrNull()?.takeIf { it > 0 } ?: 255 }
    var other: Float
        get() = (Nano.get(OTHER).toIntOrNull()?.takeIf { it > 0 } ?: Nano.get(KEPT).toIntOrNull() ?: steps / 2) / steps.toFloat()
        set(v) { val s = "${(v * steps).roundToInt().coerceIn(1, steps)}"; Nano.quietly(OTHER, s); Nano.quietly(KEPT, s) }
}

/** The second screen's page for the device itself: heat, brightness, sound, and on GammaOS its speed and its fan. */
@SuppressLint("ViewConstructor")
class DevicePage(context: Context) : LinearLayout(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private var hands = Executors.newSingleThreadExecutor()
    private val audio = context.getSystemService(AudioManager::class.java)
    /** A finger is on a slider: it isn't turning the page. */
    var held = false; private set

    private inner class Fact(name: String) {
        val value = Glass.text(context, 19f, bold = true).apply { gravity = Gravity.CENTER; maxLines = 1; text = "…" }
        val view = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.CENTER; addView(value); addView(Glass.text(context, 12f, Glass.MUTED).apply { text = name; gravity = Gravity.CENTER }) }
        /** What the device doesn't tell isn't there. */
        fun set(s: String?, hot: Boolean = false) { view.visibility = if (s == null) View.GONE else View.VISIBLE; value.text = s.orEmpty(); value.setTextColor(if (hot) Color.rgb(255, 150, 110) else Glass.INK) }
    }
    private val cpu = Fact("CPU"); private val gpu = Fact("GPU"); private val speed = Fact("Speed"); private val memory = Fact("Memory"); private val power = Fact("Battery"); private val warm = Fact("Battery heat")

    private inner class Slide(val low: Glyph, val high: Glyph, val name: String, val write: (Float) -> Unit) : View(context) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        var at = 0f; set(v) { field = v; invalidate() }
        var holding = false
        private val left get() = dp(42).toFloat(); private val right get() = width - dp(42).toFloat()
        init { contentDescription = name }
        override fun onDraw(c: Canvas) {
            val s = dp(22).toFloat(); val y = height * (if (name.isEmpty()) .5f else .62f); val t = dp(6).toFloat(); val x = left + (right - left) * at.coerceIn(0f, 1f)
            Glyphs.draw(c, low, dp(8).toFloat(), y - s / 2, s, Glass.MUTED); Glyphs.draw(c, high, width - dp(8) - s, y - s / 2, s, Glass.MUTED)
            pen.color = Color.argb(60, 255, 255, 255); c.drawRoundRect(left, y - t / 2, right, y + t / 2, t, t, pen)
            pen.color = Glass.MINT; c.drawRoundRect(left, y - t / 2, x, y + t / 2, t, t, pen); c.drawCircle(x, y, dp(if (holding) 12 else 10).toFloat(), pen)
            if (name.isNotEmpty()) { pen.color = Glass.MUTED; pen.textSize = dp(12).toFloat(); c.drawText(name, left, y - dp(14), pen) }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { holding = true; held = true }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { holding = false; held = false } }
            at = ((e.x - left) / (right - left)).coerceIn(0f, 1f); write(at); return true
        }
    }

    /** Only the last wish counts: a finger is faster than the system. */
    @Volatile private var wish: Float? = null
    private val light = Slide(Glyph.SUN_LOW, Glyph.SUN_HIGH, if (Vitals.split) (if (Vitals.otherIsTop) "Bottom screen" else "Top screen") else "") { v -> brightness(v) }
    private val light2 = if (!Vitals.split) null else Slide(Glyph.SUN_LOW, Glyph.SUN_HIGH, if (Vitals.otherIsTop) "Top screen" else "Bottom screen") { v -> val idle = wish == null; wish = v; if (idle) work { val w = wish; wish = null; if (w != null) Vitals.other = w } }
    private val sound = Slide(Glyph.SOUND_LOW, Glyph.SOUND_HIGH, "") { v -> runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0) } }

    private inner class Switch(val name: String, val prop: String, val all: List<Pair<String, String>>) {
        var now = ""
        val view = Glass.text(context, 15f, bold = true).apply { gravity = Gravity.CENTER; background = Glass.pill(context, true); setOnClickListener { next() } }
        fun show(v: String) { now = v; view.text = "$name: ${all.firstOrNull { it.first == v }?.second ?: all[0].second}" }
        private fun next() {
            val to = all[(all.indexOfFirst { it.first == now } + 1).mod(all.size)].first; show(to)
            work { Nano.set(prop, to); val real = Nano.get(prop); if (real != to) post { show(real); says.text = "This device doesn't let FITA change that."; says.visibility = View.VISIBLE } }
        }
    }
    private val switches = listOfNotNull(if (Vitals.gamma) Switch("Performance", Vitals.POWER, Vitals.powers) else null, if (Vitals.hasFan) Switch("Fan", Vitals.FAN, Vitals.fans) else null)
    private val says: TextView = Glass.text(context, 14f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(6), dp(8), dp(6)); visibility = View.GONE }

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER
        addView(LinearLayout(context).apply { for (f in listOf(cpu, gpu, warm, speed, memory, power)) { f.view.visibility = View.GONE; addView(f.view, LayoutParams(0, -2, 1f)) } }, LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        for (s in listOfNotNull(light2.takeIf { Vitals.otherIsTop }, light, light2.takeIf { !Vitals.otherIsTop }, sound)) addView(s, LayoutParams(-1, dp(if (s.name.isEmpty()) 46 else 54)))
        if (switches.isNotEmpty()) addView(LinearLayout(context).apply { for (s in switches) { s.show(""); addView(s.view, LayoutParams(0, dp(46), 1f).apply { setMargins(dp(5), dp(6), dp(5), 0) }) } }, LayoutParams(-1, -2))
        says.setOnClickListener { if (!Settings.System.canWrite(context)) runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        addView(says)
    }

    private fun work(job: () -> Unit) { runCatching { hands.execute { runCatching(job) } } }

    private fun brightness(v: Float) {
        if (!Settings.System.canWrite(context)) { says.text = "Tap here to let FITA change the brightness"; says.visibility = View.VISIBLE; return }
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v.coerceIn(.01f, 1f) * 255).roundToInt())
        }
    }

    private val look = object : Runnable { override fun run() { read(); postDelayed(this, 2000) } }
    private fun read() {
        if (!light.holding) light.at = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        if (!sound.holding) sound.at = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
        val m = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        memory.set("%.1f / %.0f GB".format((m.totalMem - m.availMem) / 1e9, m.totalMem / 1e9))
        val b = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        power.set(b?.let { "${it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)}%" + if (it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) " +" else "" })
        val heat = b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10)?.takeIf { it > 0 }
        work {
            val c = Vitals.cpu; val g = Vitals.gpu; val s = Vitals.clock; val other = if (light2 != null) Vitals.other else 0f; val states = switches.map { Nano.get(it.prop) }
            post {
                cpu.set(c?.let { "$it°" }, (c ?: 0) >= 80); gpu.set(g?.let { "$it°" }, (g ?: 0) >= 80); speed.set(s?.let { "%.1f GHz".format(it / 1000f) })
                // Where the processor's heat is a secret, the battery's says something too.
                warm.set(if (c == null) heat?.let { "$it°" } else null, (heat ?: 0) >= 45)
                light2?.let { if (!it.holding) it.at = other }
                switches.forEachIndexed { n, w -> w.show(states[n]) }
                if (Settings.System.canWrite(context) && "brightness" in says.text) says.visibility = View.GONE
            }
        }
    }

    fun show(on: Boolean) { removeCallbacks(look); held = false; visibility = if (on) View.VISIBLE else View.GONE; if (on) { if (hands.isShutdown) hands = Executors.newSingleThreadExecutor(); post(look) } }
    override fun onDetachedFromWindow() { removeCallbacks(look); hands.shutdown(); super.onDetachedFromWindow() }
}
