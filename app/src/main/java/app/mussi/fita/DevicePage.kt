package app.mussi.fita

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the device tells about itself, as far as it lets an app read it. Not on the main thread. */
private object Vitals {
    private fun read(path: String) = runCatching { File(path).readText().trim() }.getOrNull()
    private fun number(path: String) = read(path)?.toLongOrNull()?.takeIf { it > 0 }
    private fun degrees(path: String?): Int? = path?.let(::read)?.toIntOrNull()?.let { if (it > 1000) it / 1000 else it }?.takeIf { it in 5..130 }
    private val zones by lazy { (0 until 120).mapNotNull { n -> read("/sys/class/thermal/thermal_zone$n/type")?.let { it.lowercase() to "/sys/class/thermal/thermal_zone$n/temp" } } }
    /** The sensor for [names], the first that is there and answers sensibly. */
    private fun sensor(vararg names: String) = names.firstNotNullOfOrNull { name -> zones.firstOrNull { it.first.startsWith(name) && degrees(it.second) != null }?.second }
    private val chipAt by lazy { sensor("soc", "cpuss", "cpu", "apss", "mtktscpu", "tsens") }
    private val gpuAt by lazy { sensor("gpu") }
    val chip get() = degrees(chipAt)
    val gpuHeat get() = degrees(gpuAt)

    private val cores by lazy { (0 until 16).map { "/sys/devices/system/cpu/cpu$it/cpufreq" }.filter { File(it).exists() } }
    /** The fastest core now, in MHz, and what that one can do. */
    val cpu: Pair<Int, Float>? get() = cores.mapNotNull { c -> number("$c/scaling_cur_freq")?.let { it to c } }.maxByOrNull { it.first }?.takeIf { it.first > 100_000 }?.let { (now, c) -> (now / 1000).toInt() to now / (number("$c/cpuinfo_max_freq") ?: now).toFloat() }
    /** Where the graphics' speed is told: Qualcomm's own place, or a "devfreq" by its name. */
    private val gpuFrom: Pair<String, String>? by lazy {
        val k = "/sys/class/kgsl/kgsl-3d0"
        if (number("$k/gpuclk") != null) "$k/gpuclk" to "$k/max_gpuclk"
        else File("/sys/class/devfreq").list().orEmpty().filter { n -> listOf("gpu", "mali", "kgsl").any { it in n.lowercase() } }.map { "/sys/class/devfreq/$it" }.firstOrNull { number("$it/cur_freq") != null }?.let { "$it/cur_freq" to "$it/max_freq" }
    }
    val gpu: Pair<Int, Float>? get() = gpuFrom?.let { (at, most) -> number(at)?.let { now -> (now / 1_000_000).toInt() to now / (number(most) ?: now).toFloat() } }

    // ---- GammaOS's own switches. Their names and values are in its public source. ----
    const val POWER = "persist.gammaos.performance_mode"; const val FAN = "persist.gammaos.fan_mode"; const val SOUND = "persist.sys.gammaeq.enable"; const val PICTURE = "persist.gammaos.shader.enable"
    const val SPLIT = "persist.gammaos.multidisplay.split_brightness"
    private const val OTHER = "sys.gammaos.multidisplay.split_brightness.d1.override"; private const val KEPT = "persist.gammaos.multidisplay.split_brightness.d1.last"; private const val TOP = "persist.gammaos.nano.cc.d1_is_top"
    @Volatile private var props = emptyMap<String, String>()
    private var asked = false
    /** All at once: asking for each alone would start a program for each. */
    fun ask() {
        // Another system has none of these, and gets none.
        if (asked && !gamma) return
        asked = true
        props = runCatching { ProcessBuilder("getprop").redirectErrorStream(true).start().inputStream.bufferedReader().useLines { all -> all.filter { "gamma" in it }.mapNotNull { l -> l.split("]: [").takeIf { it.size == 2 }?.let { it[0].removePrefix("[") to it[1].removeSuffix("]") } }.toMap() } }.getOrDefault(props)
    }
    fun prop(name: String) = props[name].orEmpty()
    fun lit(name: String) = prop(name).let { it == "1" || it == "true" }
    fun put(name: String, value: String) { Nano.set(name, value); ask() }
    val gamma get() = prop("ro.gammaos.nano.available") == "true" || prop(POWER).isNotEmpty()
    val fan get() = gamma && (prop(FAN).isNotEmpty() || lit("persist.gammaos.nano.cc.fantile"))

    /** With split brightness one of the two screens has its own. It is told in that screen's own steps. */
    val split get() = gamma && lit(SPLIT)
    val otherIsTop get() = prop(TOP).isEmpty() || lit(TOP)
    private val steps by lazy { val n = if (otherIsTop) "top" else "bottom"; number("/sys/class/backlight/" + prop("persist.gammaos.nano.cc.bl_$n").ifEmpty { if (otherIsTop) "backlight1" else "backlight" } + "/max_brightness")?.toInt() ?: 255 }
    var other: Float
        get() = (prop(OTHER).toIntOrNull()?.takeIf { it > 0 } ?: prop(KEPT).toIntOrNull() ?: steps / 2) / steps.toFloat()
        set(v) { val s = "${(v * steps).roundToInt().coerceIn(1, steps)}"; Nano.quietly(OTHER, s); Nano.quietly(KEPT, s) }
}

/** The second screen's page for the device itself: what it does, how it is, and its light and sound. */
@SuppressLint("ViewConstructor")
class DevicePage(context: Context, private val sleep: () -> Unit) : ScrollView(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private var hands = Executors.newSingleThreadExecutor()
    private val audio = context.getSystemService(AudioManager::class.java)
    /** A finger is on a slider: it isn't turning the page. */
    var held = false; private set
    private val can get() = Settings.System.canWrite(context)

    // ---- Parts -----------------------------------------------------------------

    private inner class Tile(val glyph: Glyph, name: String, val press: Tile.() -> Unit) {
        private val picture = GlyphView(context, glyph)
        private val state = Glass.text(context, 12f, Glass.MUTED).apply { maxLines = 1; setPadding(0, dp(3), 0, 0) }
        val view = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(6), 0); contentDescription = name
            addView(picture, LinearLayout.LayoutParams(dp(22), dp(22)).apply { rightMargin = dp(9) })
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(Glass.text(context, 13.5f, bold = true).apply { text = name; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }); addView(state) }, LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener { alpha = .5f; animate().alpha(1f).setDuration(220).start(); press() }
        }
        fun set(says: String, lit: Boolean, glyph: Glyph = this.glyph) {
            state.text = says; state.setTextColor(if (lit) Glass.MINT else Glass.MUTED); picture.set(glyph, if (lit) Glass.MINT else Glass.INK)
            view.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat(); val m = Glass.MINT
                setColor(if (lit) Color.argb(44, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(26, 255, 255, 255))
                setStroke(maxOf(1, dp(1)), if (lit) Color.argb(150, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(38, 255, 255, 255))
            }
        }
        init { set("", false) }
    }

    private inner class Meter(name: String) {
        private val value = Glass.text(context, 17f, bold = true).apply { maxLines = 1; text = "–" }
        private val bar = object : View(context) {
            var part = 0f; var hot = false; private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                val r = height / 2f
                pen.color = Color.argb(50, 255, 255, 255); c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, pen)
                pen.color = if (hot) HOT else Glass.MINT; c.drawRoundRect(0f, 0f, width * part.coerceIn(.02f, 1f), height.toFloat(), r, r, pen)
            }
        }
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            addView(Glass.text(context, 11.5f, Glass.MUTED).apply { text = name; maxLines = 1 }); addView(value, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3); bottomMargin = dp(5) }); addView(bar, LinearLayout.LayoutParams(-1, dp(4)))
        }
        /** What the device doesn't tell isn't there. */
        fun set(says: String?, part: Float = 0f, hot: Boolean = false) {
            view.visibility = if (says == null) View.GONE else View.VISIBLE
            value.text = says.orEmpty(); value.setTextColor(if (hot) HOT else Glass.INK); bar.part = part; bar.hot = hot; bar.invalidate()
        }
    }

    private inner class Slide(val low: Glyph, val high: Glyph, var name: String, val write: (Float) -> Unit) : View(context) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        var at = 0f; set(v) { field = v; invalidate() }
        var holding = false; private set
        private val left get() = dp(36).toFloat(); private val right get() = width - dp(12).toFloat()
        override fun onDraw(c: Canvas) {
            val s = dp(22).toFloat(); val y = height - dp(16).toFloat(); val t = dp(5).toFloat(); val x = left + (right - left) * at.coerceIn(0f, 1f)
            pen.textSize = 12f * resources.displayMetrics.scaledDensity; pen.color = Glass.MUTED; pen.textAlign = Paint.Align.LEFT; c.drawText(name, left, y - dp(13), pen)
            pen.color = Glass.INK; pen.textAlign = Paint.Align.RIGHT; c.drawText("${(at * 100).roundToInt()}%", right, y - dp(13), pen)
            Glyphs.draw(c, if (at < .5f) low else high, dp(4).toFloat(), y - s / 2, s, Glass.INK)
            pen.color = Color.argb(60, 255, 255, 255); c.drawRoundRect(left, y - t / 2, right, y + t / 2, t, t, pen)
            pen.color = Glass.MINT; c.drawRoundRect(left, y - t / 2, x, y + t / 2, t, t, pen); c.drawCircle(x, y, dp(if (holding) 11 else 9).toFloat(), pen)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { holding = true; held = true; parent.requestDisallowInterceptTouchEvent(true) }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { holding = false; held = false } }
            at = ((e.x - left) / (right - left)).coerceIn(0f, 1f); write(at); return true
        }
    }

    // ---- What is on it ------------------------------------------------------------

    private val clock = Glass.text(context, 19f, bold = true)
    private val cell = GlyphView(context, Glyph.BATTERY); private val charge = Glass.text(context, 14f, bold = true)

    private val dark = Tile(Glyph.MOON, "Sleep Screen") { sleep() }.apply { set("Touch to wake", false) }
    private val wifi = Tile(Glyph.WIFI, "Wi-Fi") { runCatching { context.startActivity(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    private val powers = listOf("stock" to "Normal", "powersave" to "Power saving", "max" to "Maximum"); private val fans = listOf("auto" to "Auto", "cool" to "Cool", "max" to "Maximum", "off" to "Off")
    private val power = Tile(Glyph.SPEED, "Performance") { next(this, Vitals.POWER, powers) }
    private val fan = Tile(Glyph.FAN, "Fan") { next(this, Vitals.FAN, fans) }
    private val sounds = Tile(Glyph.EQUALIZER, "Equalizer") { next(this, Vitals.SOUND, OFF_ON) }
    private val picture = Tile(Glyph.LINES, "Shader") { next(this, Vitals.PICTURE, OFF_ON) }
    private val split = Tile(Glyph.SCREENS, "Brightness") { next(this, Vitals.SPLIT, listOf("0" to "Linked", "1" to "Each its own")) }
    private var tiles = emptyList<Tile>()
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private val cpu = Meter("CPU"); private val gpu = Meter("GPU"); private val chip = Meter("Chip"); private val gpuHeat = Meter("GPU heat"); private val warm = Meter("Battery heat"); private val watts = Meter("Power"); private val memory = Meter("Memory")

    /** Only the last wish counts: a finger is faster than the system. */
    @Volatile private var wish: Float? = null
    private val light = Slide(Glyph.SUN_LOW, Glyph.SUN_HIGH, "Brightness", ::brightness)
    private val light2 = Slide(Glyph.SUN_LOW, Glyph.SUN_HIGH, "") { v -> val idle = wish == null; wish = v; if (idle) work { val w = wish; wish = null; if (w != null) { if (below) Below.light(context, w) else Vitals.other = w } } }.apply { visibility = View.GONE }
    /** The lower screen's own light and sound can be changed, as Retroid's and AYN's devices do. */
    @Volatile private var below = false
    @Volatile private var loud: Float? = null
    private val sound2 = Slide(Glyph.SOUND_LOW, Glyph.SOUND_HIGH, "Bottom volume") { v -> val idle = loud == null; loud = v; if (idle) work { val w = loud; loud = null; if (w != null) Below.sound(context, w) } }.apply { visibility = View.GONE }
    private val sound = Slide(Glyph.SOUND_LOW, Glyph.SOUND_HIGH, "Volume") { v -> runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0) } }
    private val lights = LinearLayout(context); private val sounds2 = LinearLayout(context)
    private val says: TextView = Glass.text(context, 14f, Glass.MINT).apply {
        gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(4)); visibility = View.GONE
        setOnClickListener { if (!can) runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    init {
        isFillViewport = true; isVerticalScrollBarEnabled = false; isFocusable = false
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), dp(8))
                addView(clock, LinearLayout.LayoutParams(0, -2, 1f)); addView(cell, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(6) }); addView(charge)
            })
            addView(rows)
            addView(LinearLayout(context).apply { setPadding(dp(4), dp(12), dp(4), dp(4)); for (m in listOf(cpu, gpu, chip, gpuHeat, warm, watts, memory)) addView(m.view, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }) })
            addView(lights.apply { for (s in listOf(light, light2)) addView(s, LinearLayout.LayoutParams(0, dp(50), 1f)) })
            addView(sounds2.apply { for (s in listOf(sound, sound2)) addView(s, LinearLayout.LayoutParams(0, dp(50), 1f)) })
            addView(says)
        }, LayoutParams(-1, -2))
        lay(listOf(dark, wifi))
    }

    /** Up to four beside each other, as wide as the page. */
    private fun lay(now: List<Tile>) {
        if (now == tiles) return
        tiles = now; rows.removeAllViews()
        val each = if (now.size <= 4) now.size else (now.size + 1) / 2
        for (some in now.chunked(each)) rows.addView(LinearLayout(context).apply {
            for (t in some) { (t.view.parent as? LinearLayout)?.removeView(t.view); addView(t.view, LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
            repeat(each - some.size) { addView(View(context), LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
        })
    }

    private fun work(job: () -> Unit) { runCatching { hands.execute { runCatching(job) } } }

    private fun next(t: Tile, prop: String, all: List<Pair<String, String>>) {
        val to = all[(all.indexOfFirst { it.first == Vitals.prop(prop) }.coerceAtLeast(0) + 1).mod(all.size)]
        t.set(to.second, to != all[0])
        work { Vitals.put(prop, to.first); val ok = Vitals.prop(prop) == to.first; post { if (!ok) { says.text = "This device doesn't let FITA change that."; says.visibility = View.VISIBLE }; show() } }
    }

    private fun brightness(v: Float) {
        if (!can) { says.text = "Tap here to let FITA change the brightness"; says.visibility = View.VISIBLE; return }
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v.coerceIn(.01f, 1f) * 255).roundToInt())
        }
    }

    // ---- Looking after it ------------------------------------------------------------

    private val look = object : Runnable { override fun run() { read(); postDelayed(this, 2500) } }
    private fun read() {
        clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        if (!light.holding) light.at = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        if (!sound.holding) sound.at = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
        val m = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val used = m.totalMem - m.availMem
        memory.set("%.1f GB".format(used / 1e9), used / m.totalMem.toFloat())
        val b = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val fed = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val part = b?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1).toFloat() } ?: 0f
        cell.set(Glyph.BATTERY, if (fed) Glass.MINT else Glass.INK, part); charge.text = "${(part * 100).roundToInt()}%"
        val heat = b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10)?.takeIf { it > 0 }
        val volts = (b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
        if (says.text.contains("brightness") && can) says.visibility = View.GONE
        work {
            // Told in millionths, by some in thousandths.
            val flow = abs(context.getSystemService(BatteryManager::class.java).getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)).takeIf { it != Long.MIN_VALUE && it > 0 }?.let { if (it < 10_000) it / 1000f else it / 1e6f }
            val c = Vitals.cpu; val g = Vitals.gpu; val t = Vitals.chip; val gt = Vitals.gpuHeat
            if (!held) Vitals.ask()
            below = !Vitals.gamma && Below.here(context)
            val lit = if (below && !held) Below.light() else null; val heard = if (below && !held) Below.sound() else null
            post {
                cpu.set(c?.let { "%.1f GHz".format(it.first / 1000f) }, c?.second ?: 0f); gpu.set(g?.let { "${it.first} MHz" }, g?.second ?: 0f)
                chip.set(t?.let { "$it°" }, (t ?: 0) / 100f, (t ?: 0) >= 80); gpuHeat.set(gt?.let { "$it°" }, (gt ?: 0) / 100f, (gt ?: 0) >= 80)
                // Where the chip's heat is a secret, the battery's says something too.
                warm.set(if (t == null) heat?.let { "$it°" } else null, (heat ?: 0) / 60f, (heat ?: 0) >= 45)
                watts.set(flow?.let { it * volts }?.takeIf { it in .05f..60f }?.let { "%.1f W".format(it) }, (flow ?: 0f) * volts / 15f)
                show()
                if (lit != null && !light2.holding && wish == null) light2.at = lit
                if (heard != null && !sound2.holding && loud == null) sound2.at = heard
            }
        }
    }

    /** The switches as they are. */
    private fun show() {
        val on = Settings.Global.getInt(context.contentResolver, Settings.Global.WIFI_ON, 0) != 0
        wifi.set(if (on) "On" else "Off", on, if (on) Glyph.WIFI else Glyph.WIFI_OFF)
        fun state(t: Tile, prop: String, all: List<Pair<String, String>>) { val at = all.firstOrNull { it.first == Vitals.prop(prop) } ?: all[0]; t.set(at.second, at != all[0]) }
        state(power, Vitals.POWER, powers); state(fan, Vitals.FAN, fans)
        for ((t, p) in listOf(sounds to Vitals.SOUND, picture to Vitals.PICTURE)) t.set(if (Vitals.lit(p)) "On" else "Off", Vitals.lit(p))
        split.set(if (Vitals.split) "Each its own" else "Linked", Vitals.split)
        val gamma = Vitals.gamma
        lay(listOfNotNull(dark, power.takeIf { gamma }, fan.takeIf { Vitals.fan }, split.takeIf { gamma }, sounds.takeIf { gamma }, picture.takeIf { gamma }, wifi))
        val two = Vitals.split || below
        sound2.visibility = if (below) View.VISIBLE else View.GONE
        (if (below) "Top volume" else "Volume").let { if (sound.name != it) { sound.name = it; sound.invalidate() } }
        light2.visibility = if (two) View.VISIBLE else View.GONE
        val names = if (!two) "Brightness" to "" else if (below) "Top brightness" to "Bottom brightness" else if (Vitals.otherIsTop) "Bottom screen" to "Top screen" else "Top screen" to "Bottom screen"
        if (light.name != names.first || light2.name != names.second) {
            light.name = names.first; light2.name = names.second; light.invalidate(); light2.invalidate()
            // The upper screen's first.
            val first = if (two && !below && Vitals.otherIsTop) light2 else light
            if (lights.getChildAt(0) !== first) { lights.removeView(first); lights.addView(first, 0) }
        }
        if (Vitals.split && !light2.holding) light2.at = Vitals.other
    }

    fun show(on: Boolean) { removeCallbacks(look); held = false; visibility = if (on) View.VISIBLE else View.GONE; if (on) { if (hands.isShutdown) hands = Executors.newSingleThreadExecutor(); post(look) } }
    override fun onDetachedFromWindow() { removeCallbacks(look); hands.shutdown(); super.onDetachedFromWindow() }

    private companion object { val HOT = Color.rgb(255, 150, 110); val OFF_ON = listOf("0" to "Off", "1" to "On") }
}
