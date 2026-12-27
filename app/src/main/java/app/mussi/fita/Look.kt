package app.mussi.fita

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.mussi.fita.core.Effort
import app.mussi.fita.core.Looks
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.time.LocalTime

/** What the player chose for the room, the shelf's wood, the colour and the sounds. */
object Look {
    private fun prefs(c: Context) = c.getSharedPreferences("look", Context.MODE_PRIVATE)
    private fun own(c: Context, soft: Boolean) = File(c.filesDir, if (soft) "room_soft.jpg" else "room.jpg")
    fun hasOwn(c: Context) = own(c, false).isFile && own(c, true).isFile

    /** Bedroom, and those in assets/themes: a folder each, with theme.json, cloth.png and a picture for every hour. */
    private var kinds: List<Looks.Theme>? = null
    @Synchronized fun themes(c: Context): List<Looks.Theme> = kinds ?: (listOf(Looks.bedroom) + c.assets.list("themes").orEmpty().sorted().mapNotNull { id ->
        runCatching { c.assets.open("themes/$id/theme.json").bufferedReader().use { read(id, JSONObject(it.readText())) } }.onFailure { android.util.Log.w("FITA", "The theme $id can't be read", it) }.getOrNull()
    }).also { kinds = it }
    private fun read(id: String, o: JSONObject): Looks.Theme {
        fun row(a: JSONArray) = FloatArray(a.length()) { a.getDouble(it).toFloat() }
        val f = o.getJSONObject("flag")
        return Looks.Theme(id, o.getString("name"), row(o.getJSONArray("screen")), row(o.getJSONArray("lamp")), o.getJSONArray("window").let { w -> List(w.length()) { row(w.getJSONArray(it)) } }, row(o.getJSONArray("poster")), row(f.getJSONArray("at")),
            row(f.getJSONArray("sag")), row(f.getJSONArray("cloth")), row(o.getJSONArray("light")), Looks.woods.indexOfFirst { it.first == o.optString("shelf") }.coerceAtLeast(0), Looks.colours.indexOfFirst { it.first == o.optString("color") }.coerceAtLeast(0), o.optString("hang").ifEmpty { null },
            fire = o.optJSONArray("fire")?.let(::row), falls = when (o.optString("falls")) { "snow" -> 2; "meteors" -> 3; else -> 1 }, called = o.optJSONObject("hours")?.let { h -> h.keys().asSequence().associateWith { h.getString(it) } }.orEmpty())
    }
    /** With the player's own picture there is no theme to it; the bedroom's stands in. */
    fun isOwn(c: Context) = prefs(c).run { getString("theme", null)?.let { it == "own" } ?: (getString("room", null) == "own") } && hasOwn(c)
    fun theme(c: Context): Looks.Theme = prefs(c).getString("theme", null).let { id -> if (isOwn(c)) Looks.bedroom else themes(c).firstOrNull { it.id == id } ?: Looks.bedroom }
    /** Null: the player's own picture. Its shelf, colour and poster come with it, as they were left there. */
    fun theme(c: Context, t: Looks.Theme?) { prefs(c).edit().putString("theme", t?.id ?: "own").apply(); dress(c) }
    fun themeName(c: Context) = if (isOwn(c)) "My Picture" else theme(c).name
    /** The next one, or the one before. */
    fun turn(c: Context, by: Int) {
        val all: List<Looks.Theme?> = themes(c) + if (hasOwn(c)) listOf(null) else emptyList()
        theme(c, all[Math.floorMod(all.indexOf(if (isOwn(c)) null else theme(c)) + by, all.size)])
    }
    /** What is kept for each theme by itself. */
    fun key(c: Context, what: String) = theme(c).let { if (it.id == "bedroom") what else "$what ${it.id}" }

    fun room(c: Context): Looks.Room = Looks.room(prefs(c).getString("room", null))?.takeIf { it.id != "own" } ?: Looks.rooms[0]
    fun room(c: Context, r: Looks.Room) = prefs(c).edit().putString("room", r.id).apply()
    /** The room as it is now: the clock's, when it follows the clock. */
    fun now(c: Context): Looks.Room = if (isOwn(c)) Looks.room("own")!! else room(c).let { r -> if (r.id == "clock") Looks.at(LocalTime.now().hour) else r }
    /** Differs when the picture does. */
    fun mark(c: Context): String = now(c).id.let { if (it == "own") it + own(c, false).lastModified() else theme(c).id + " " + it + Decor.mark(c) }

    private var kept: Pair<String, Bitmap>? = null
    /** The room, with what the player hung in it. */
    fun picture(c: Context, soft: Boolean): Bitmap {
        val id = now(c).id
        fun read(soft: Boolean, change: Boolean) = open(c, soft).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = change })!! }
        if (id == "own" || !Decor.any(c)) return read(soft, false)
        val mark = mark(c); if (soft) synchronized(this) { kept?.takeIf { it.first == mark }?.let { return it.second } }
        val hung = read(false, true).also { Decor.hangIn(c, it, id) }
        if (!soft) return hung
        return read(true, true).also { Decor.blurIn(it, read(false, false), hung, if (theme(c).id == "bedroom" && id == "sunset") 3f else 5f); synchronized(this) { kept = mark to it } }
    }

    private fun open(c: Context, soft: Boolean): InputStream = now(c).id.let { id ->
        if (id == "own") own(c, soft).inputStream() else c.assets.open((if (theme(c).id != "bedroom") "themes/${theme(c).id}/$id" else if (id == "sunset") "bedroom" else "rooms/$id") + (if (soft) "_soft" else "") + ".webp")
    }

    var wood: Int = 0; private set
    fun wood(c: Context, i: Int) { prefs(c).edit().putInt(key(c, "wood"), i).apply(); wood = Looks.woods[i].second }
    fun woodAt(c: Context) = prefs(c).getInt(key(c, "wood"), theme(c).wood).coerceIn(Looks.woods.indices)
    fun colour(c: Context, i: Int) { prefs(c).edit().putInt(key(c, "colour"), i).apply(); Glass.MINT = Looks.colours[i].second or (0xFF shl 24) }
    fun colourAt(c: Context) = prefs(c).getInt(key(c, "colour"), theme(c).colour).coerceIn(Looks.colours.indices)
    fun sounds(c: Context) = prefs(c).getBoolean("sounds", true)
    fun sounds(c: Context, on: Boolean) { prefs(c).edit().putBoolean("sounds", on).apply(); Sounds.on(c, on) }

    /** Before anything is drawn. */
    fun start(c: Context) { dress(c); Sounds.on(c, sounds(c)) }
    private fun dress(c: Context) { wood = Looks.woods[woodAt(c)].second; Glass.MINT = Looks.colours[colourAt(c)].second or (0xFF shl 24) }

    /** A picture of the player's own, cut to the room's shape. Off the main thread. */
    fun take(c: Context, from: Uri) {
        val w = 1672; val h = 941
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, from)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = maxOf(w / info.size.width.toFloat(), h / info.size.height.toFloat()).coerceAtMost(1f)
            d.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt()))
        }
        fun cut(w: Int, h: Int, b: Bitmap) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { to ->
            val k = maxOf(w / b.width.toFloat(), h / b.height.toFloat()); val bw = b.width * k; val bh = b.height * k
            Canvas(to).apply { drawColor(Color.BLACK) }.drawBitmap(b, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        fun keep(b: Bitmap, soft: Boolean) { val next = File(c.filesDir, "room.new"); next.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; check(next.renameTo(own(c, soft))) }
        val whole = cut(w, h, b)
        // Small steps down and up again: far out of focus.
        var small = whole; for (k in intArrayOf(2, 4, 8, 16, 32)) small = Bitmap.createScaledBitmap(small, w / k, h / k, true)
        for (n in intArrayOf(96, 192, 384)) small = Bitmap.createScaledBitmap(small, n, n * 9 / 16, true)
        keep(small, true); keep(whole, false)
    }
}

/** FITA's few sounds (tools/sounds/make.py), as loud as the player's music. */
object Sounds {
    enum class Of(val raw: Int, val gain: Float) {
        TICK(R.raw.tick, .5f), ENTER(R.raw.enter, .7f), LEAVE(R.raw.leave, .7f), OPEN(R.raw.open, .7f), SHUT(R.raw.shut, .7f), SLOT(R.raw.slot, .9f), DOOR(R.raw.door, .8f), POWER(R.raw.power, .8f), SCREEN(R.raw.tv, .8f), LOVE(R.raw.love, .7f),
        COIN(R.raw.coin, .7f), LEVEL(R.raw.level, .8f), MUNCH(R.raw.munch, .8f), SPLASH(R.raw.splash, .7f), SQUEAK(R.raw.squeak, .6f),
    }
    private var pool: SoundPool? = null
    private val ids = HashMap<Of, Int>()
    private val hand = Handler(Looper.getMainLooper())
    private var ticked = 0L

    fun on(c: Context, on: Boolean) {
        if (!on) { pool?.release(); pool = null; ids.clear(); return }
        if (pool != null) return
        pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            .also { p -> for (s in Of.entries) ids[s] = p.load(c.applicationContext, s.raw, 1) }
    }
    /** Main thread. [after] milliseconds from now. */
    fun play(s: Of, after: Long = 0) {
        if (after > 0) { hand.postDelayed({ play(s) }, after); return }
        if (s == Of.TICK) { val now = SystemClock.uptimeMillis(); if (now - ticked < 60) return; ticked = now }
        val p = pool ?: return; ids[s]?.let { p.play(it, s.gain, s.gain, 1, 0, 1f) }
    }
}

/** Beside the shelf, so each choice is seen at once. */
class LookPanel(private val activity: Activity, private val changed: () -> Unit, private val capy: Pair<() -> Boolean, (Boolean) -> Unit>, private val poster: () -> Unit, private val flag: () -> Unit, private val pick: () -> Unit) : GlassDialog(activity) {
    private class Row(val name: String, val value: () -> String, val turn: (Int) -> Unit, val press: (() -> Unit)? = null)
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = android.widget.ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; overScrollMode = android.view.View.OVER_SCROLL_NEVER; addView(column) }
    private var lit = 0
    private val rows: List<Row> = listOf(
        Row("Theme", { Look.themeName(activity) }, { by -> Look.turn(activity, by) }),
        Row("Time of Day", { if (Look.isOwn(activity)) "As It Is" else Look.theme(activity).hour(Look.room(activity)) }, { by -> if (!Look.isOwn(activity)) Look.room(activity, Looks.hours[Math.floorMod(Looks.hours.indexOf(Look.room(activity)) + by, Looks.hours.size)]) }),
        Row("Poster", { Decor.poster(activity) ?: "Space" }, {}, { dismiss(); poster() }),
        Row("Flag", { Decor.flagName(activity) }, {}, { dismiss(); flag() }),
        Row("Shelf", { Looks.woods[Look.woodAt(activity)].first }, { by -> Look.wood(activity, Math.floorMod(Look.woodAt(activity) + by, Looks.woods.size)) }),
        Row("Color", { Looks.colours[Look.colourAt(activity)].first }, { by -> Look.colour(activity, Math.floorMod(Look.colourAt(activity) + by, Looks.colours.size)) }),
        Row("Sounds", { if (Look.sounds(activity)) "On" else "Off" }, { Look.sounds(activity, !Look.sounds(activity)); Sounds.play(Sounds.Of.ENTER, 250) }),
        Row("Cappy on the Shelf", { if (capy.first()) "On" else "Off" }, { capy.second(!capy.first()) }),
        Row("Graphics", { Speed.wanted(activity)?.label ?: "Auto: ${Speed.now(activity).label}" }, { by ->
            val all = listOf<Effort?>(null) + Effort.entries
            Speed.want(activity, all[Math.floorMod(all.indexOf(Speed.wanted(activity)) + by, all.size)])
        }),
        Row("Use My Own Picture", { if (Look.hasOwn(activity)) "Change" else "Choose" }, {}, { dismiss(); pick() }),
    )

    init {
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(16), dp(16), dp(16), dp(12))
            addView(Glass.text(activity, 20f, bold = true).apply { text = "Look and Sound"; setPadding(dp(8), 0, 0, dp(10)) })
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Glass.text(activity, 12f, Glass.MUTED).apply {
                text = "◀ ▶  Change     B  Done"; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0)
                // How smooth it is with what was just chosen.
                val look = object : Runnable { override fun run() { if (Speed.rate > 0) text = "◀ ▶  Change     B  Done     ${Speed.rate} fps"; if (isAttachedToWindow) postDelayed(this, 700) } }
                postDelayed(look, 700)
            })
        })
        window?.apply { setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setDimAmount(0f); setGravity(Gravity.END or Gravity.CENTER_VERTICAL); setLayout(minOf(dp(320), activity.resources.displayMetrics.widthPixels / 2), ViewGroup.LayoutParams.WRAP_CONTENT) }
        fill()
    }

    private fun fill() {
        column.removeAllViews()
        for ((i, r) in rows.withIndex()) column.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(10)); background = Glass.pill(activity, i == lit)
            addView(Glass.text(activity, 15f).apply { text = r.name }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Glass.text(activity, 14f, Glass.MINT, bold = true).apply { text = if (r.press == null) "◀ ${r.value()} ▶" else r.value() })
            setOnClickListener { lit = i; does(1) }
        })
        scroll.post { column.getChildAt(lit)?.let { v -> scroll.scrollTo(0, v.top - (scroll.height - v.height) / 2) } }
    }
    private fun does(by: Int) { val r = rows[lit]; if (r.press != null) { r.press.invoke(); return }; r.turn(by); Sounds.play(Sounds.Of.TICK); changed(); fill() }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { lit = Glass.step(lit, -1, rows.size, first); fill() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { lit = Glass.step(lit, 1, rows.size, first); fill() }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> if (first && rows[lit].press == null) does(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> if (first && rows[lit].press == null) does(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) does(1)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_START -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
