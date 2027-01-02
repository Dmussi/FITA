package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import app.mussi.fita.core.Mirror
import app.mussi.fita.core.Slang
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.hypot

/** The game as it is and as it would be, with a line between them that can be moved, and a glass over one place. */
@SuppressLint("ViewConstructor")
private class Compare(context: Context) : View(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG); private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(13).toFloat(); typeface = android.graphics.Typeface.DEFAULT_BOLD; color = Glass.INK }
    private val round = Path(); private val put = Matrix(); private val plain = Paint(); private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
    var before: Bitmap? = null; var after: Bitmap? = null
    var name = ""
    /** What is said over the picture when there's nothing to see yet. */
    var says = ""
    /** All of it as it was. */
    var bare = false; set(v) { if (field != v) { field = v; invalidate() } }
    private var split = .5f; private var glassX = .7f; private var glassY = .32f
    private var takes = 0

    init {
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(14).toFloat()) }
        clipToOutline = true; setBackgroundColor(Color.BLACK)
    }
    private fun Canvas.picture(b: Bitmap) { put.setTranslate((width - b.width) / 2f, (height - b.height) / 2f); drawBitmap(b, put, plain) }
    private fun Canvas.label(s: String, x: Float, right: Boolean) {
        val w = word.measureText(s) + dp(20); val l = if (right) x - w else x; val t = dp(8).toFloat(); val h = dp(26).toFloat()
        pen.style = Paint.Style.FILL; pen.color = Color.argb(190, 14, 15, 22); drawRoundRect(l, t, l + w, t + h, h / 2, h / 2, pen); drawText(s, l + dp(10), t + h / 2 - (word.ascent() + word.descent()) / 2, word)
    }
    override fun onDraw(c: Canvas) {
        val b = before ?: return; val a = after; val line = if (bare || a == null) width.toFloat() else split * width
        c.picture(b)
        if (a != null && line < width) { c.save(); c.clipRect(line, 0f, width.toFloat(), height.toFloat()); c.picture(a); c.restore() }
        if (line > dp(80)) c.label("Clean", if (line < width) line - dp(8) else dp(8).toFloat(), line < width)
        if (a != null && line < width - dp(60)) c.label(name, line + dp(8), false)
        if (a == null && says.isNotEmpty()) c.label(says, width - dp(8).toFloat(), true)
        if (line < width) {
            pen.style = Paint.Style.FILL; pen.color = Glass.INK; c.drawRect(line - dp(1), 0f, line + dp(1), height.toFloat(), pen)
            val y = height * .62f; c.drawCircle(line, y, dp(15).toFloat(), pen)
            pen.color = Color.rgb(28, 30, 42); pen.style = Paint.Style.STROKE; pen.strokeWidth = dp(2).toFloat()
            for (s in listOf(-1, 1)) { c.drawLine(line + s * dp(5), y - dp(4), line + s * dp(9), y, pen); c.drawLine(line + s * dp(9), y, line + s * dp(5), y + dp(4), pen) }
        }
        // The glass, and what it looks at.
        val x = glassX * width; val y = glassY * height; val r = minOf(dp(62).toFloat(), height * .26f)
        val gx = width - r - dp(10); val gy = height - r - dp(10)
        pen.style = Paint.Style.STROKE; pen.strokeWidth = dp(2).toFloat(); pen.color = Color.argb(210, 20, 22, 32); c.drawCircle(x, y, dp(12).toFloat(), pen); pen.color = Glass.INK; c.drawCircle(x, y, dp(10).toFloat(), pen)
        val from = if (x < line || a == null) b else a; val zoom = 5f
        c.save(); round.reset(); round.addCircle(gx, gy, r, Path.Direction.CW); c.clipPath(round); c.drawColor(Color.BLACK)
        put.setTranslate((width - from.width) / 2f - x, (height - from.height) / 2f - y); put.postScale(zoom, zoom); put.postTranslate(gx, gy); c.drawBitmap(from, put, plain); c.restore()
        pen.strokeWidth = dp(3).toFloat(); pen.color = Glass.INK; c.drawCircle(gx, gy, r, pen)
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); takes = if (hypot(e.x - glassX * width, e.y - glassY * height) < dp(34)) 1 else 2 }
            MotionEvent.ACTION_MOVE -> Unit
            else -> { takes = 0; return true }
        }
        if (takes == 1) { glassX = (e.x / width).coerceIn(.02f, .98f); glassY = (e.y / height).coerceIn(.04f, .96f) } else if (takes == 2) split = (e.x / width).coerceIn(0f, 1f)
        invalidate(); return true
    }
}

/**
 * How a game's screen looks, chosen by eye: every look on the game that is on,
 * beside the game without one, with its sliders. The game itself gets it when
 * it is taken, and on a second screen already before.
 */
@SuppressLint("ViewConstructor")
class LookPage(context: Context, private val g: Game, private val bars: Bars, private val core: String?, worn: String, mine: Boolean,
               /** The page hides the game: it isn't drawn for every step. */ private val over: Boolean,
               private val take: (look: String, mine: Boolean) -> Unit, private val more: () -> Unit, private val close: () -> Unit) : FrameLayout(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private val paint = LookPaint(context)
    private val fills = bars.fills(core)
    private val who = if (mine) bars.mine(g) else g.system.id
    /** As it was when the page opened. */
    private val was = worn.ifEmpty { NONE }
    private var mine = mine
    private var scene: Scene? = null
    private val picture = File(context.cacheDir, "fita-picture")
    private var closed = false

    private fun tinted(lit: Boolean, round: Int) = GradientDrawable().apply {
        val m = Glass.MINT; cornerRadius = dp(round).toFloat()
        setColor(if (lit) Color.argb(60, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(28, 255, 255, 255)); setStroke(maxOf(1, dp(1)), if (lit) Color.argb(190, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(46, 255, 255, 255))
    }

    // ---- The looks ------------------------------------------------------------------

    private enum class Kind { LOOK, NEW, MORE }
    private inner class Tile(val kind: Kind, val look: String) {
        /** What was moved. Kept when the look is taken. */
        var values: LinkedHashMap<String, String> = LinkedHashMap(if (kind == Kind.LOOK) bars.tuned(who, look) else emptyMap())
        val name = when (kind) { Kind.NEW -> "New"; Kind.MORE -> "More"; else -> if (look == NONE) "Clean" else bars.label(look) }
        private val image = android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.argb(60, 0, 0, 0))
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(9).toFloat()) }; clipToOutline = true
        }
        private val word = Glass.text(context, 12f, Glass.MUTED, bold = true).apply { text = name; gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(4), 0, 0) }
        private val frame = FrameLayout(context).apply {
            setPadding(dp(3), dp(3), dp(3), dp(3)); addView(image, LayoutParams(-1, -1))
            if (kind != Kind.LOOK) addView(Glass.text(context, if (kind == Kind.NEW) 26f else 20f, bold = true).apply { text = if (kind == Kind.NEW) "+" else "•••"; setShadowLayer(dp(3).toFloat(), 0f, 0f, Color.BLACK) }, LayoutParams(-2, -2, Gravity.CENTER))
        }
        val view = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(frame, LinearLayout.LayoutParams(dp(104), dp(62))); addView(word, LinearLayout.LayoutParams(dp(104), -2)); setOnClickListener { if (this@Tile === tile && kind == Kind.NEW) use() else { pick(this@Tile); if (kind == Kind.MORE) more() } } }
        fun light(on: Boolean) { frame.background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); if (on) setStroke(dp(2), Glass.MINT) }; word.setTextColor(if (on) Glass.INK else Glass.MUTED) }
        var small: Bitmap? = null; private set
        fun show(b: Bitmap?) { small = b; image.setImageBitmap(b) }
    }
    private val tiles = ArrayList<Tile>()
    private lateinit var tile: Tile
    private val row = LinearLayout(context)
    private val strip = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(24)); addView(row) }

    private fun fillRow() { row.removeAllViews(); for (t in tiles) { t.light(t === tile); row.addView(t.view, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }) } }
    private fun gather(at: String) {
        tiles.clear()
        for (l in Mirror.Look.entries) tiles += Tile(Kind.LOOK, l.name)
        for (l in bars.yours) tiles += Tile(Kind.LOOK, l)
        if (tiles.none { it.look == at }) tiles += Tile(Kind.LOOK, at)
        tiles += Tile(Kind.NEW, NONE); tiles += Tile(Kind.MORE, NONE)
        tile = tiles.first { it.kind == Kind.LOOK && it.look == at }
    }

    // ---- What is seen ----------------------------------------------------------------

    private val compare = Compare(context)
    private val title = Glass.text(context, 20f, bold = true).apply { text = "Screen Look"; maxLines = 1 }
    private val note = Glass.text(context, 13f, Glass.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(12), dp(4), dp(12), 0) }
    private val about = Glass.text(context, 13f, Glass.MUTED).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(14), dp(4), dp(8), 0) }
    private val side = FrameLayout(context)
    private var tune: TuneView? = null
    private fun chip(says: String, lit: Boolean = false) = Glass.text(context, 14f, bold = true).apply { text = says; gravity = Gravity.CENTER; maxLines = 1; setPadding(dp(14), 0, dp(14), 0); background = tinted(lit, 20); if (lit) setTextColor(Glass.MINT) }
    /** With the button it has, where buttons reach the page. */
    private fun named(key: String, says: String) = if (over) "$key   $says" else says
    private val every = chip(""); private val single = chip("")
    private fun scope() { for ((v, on, s) in listOf(Triple(every, !mine, "Every Game"), Triple(single, mine, "This Game"))) { v.text = s; v.background = if (on) tinted(true, 20) else null; v.setTextColor(if (on) Glass.MINT else Glass.MUTED) } }
    private val drop = chip(named("Select", "Delete")).apply { setOnClickListener { drop() } }
    private val go = chip(named("A", "Use This Look"), true)
    private var sure = 0L
    private val full = android.widget.ImageView(context).apply { visibility = View.GONE; setBackgroundColor(Color.BLACK); scaleType = android.widget.ImageView.ScaleType.CENTER; setOnClickListener { whole(false) } }

    @SuppressLint("ClickableViewAccessibility")
    private fun build(narrow: Boolean) {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; addView(title); addView(note, LinearLayout.LayoutParams(0, -2, 1f))
                if (over) addView(Glass.text(context, 14f, Glass.MUTED, bold = true).apply { text = "Y"; setPadding(0, 0, dp(10), 0) })
                addView(LinearLayout(context).apply { background = tinted(false, 20); for ((v, m) in listOf(every to false, single to true)) addView(v.apply { setOnClickListener { scope(m) } }, LinearLayout.LayoutParams(-2, dp(34))) })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            addView(LinearLayout(context).apply {
                orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(side, LinearLayout.LayoutParams(-1, 0, 1f)); addView(about, LinearLayout.LayoutParams(-1, dp(40))) }
                if (narrow) { addView(compare, LinearLayout.LayoutParams(-1, 0, 1.1f)); addView(right, LinearLayout.LayoutParams(-1, 0, 1f)) }
                else { addView(compare, LinearLayout.LayoutParams(0, -1, 1.65f).apply { rightMargin = dp(10) }); addView(right, LinearLayout.LayoutParams(0, -1, 1f)) }
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(strip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                fun put(v: View) = addView(v, LinearLayout.LayoutParams(-2, dp(36)).apply { rightMargin = dp(8) })
                put(chip(named("B", "Cancel")).apply { setOnClickListener { cancel() } })
                put(chip(named("L2", "Compare")).apply { isClickable = true; setOnTouchListener { _, e -> when (e.actionMasked) { MotionEvent.ACTION_DOWN -> compare.bare = true; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> compare.bare = false }; true } })
                put(chip(named("R2", "Full Screen")).apply { setOnClickListener { whole(true) } })
                put(chip(named("X", "Reset")).apply { setOnClickListener { reset() } }); put(drop)
                addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                addView(go.apply { setOnClickListener { use() } }, LinearLayout.LayoutParams(-2, dp(38)))
            })
        }, LayoutParams(-1, -1))
        addView(full, LayoutParams(-1, -1))
    }

    private fun numbers(t: Tile): Map<String, Float> {
        val l = Mirror.Look.entries.firstOrNull { it.name == bars.bare(t.look) } ?: Mirror.Look.NONE
        return mapOf("FM_LOOK" to maxOf(1, l.value).toFloat(), "FM_GRID" to if (l == Mirror.Look.NONE) 0f else bars.strength.value.toFloat()) + t.values.mapNotNull { (k, v) -> v.toFloatOrNull()?.takeIf { _ -> k.startsWith("FM_") }?.let { k to it } }
    }
    private fun plain(t: Tile) = bars.plain(t.look)

    /** The middle of the game, as much of it as there's room for. */
    private fun part(s: Scene, w: Int, h: Int, down: Float = .5f): IntArray {
        val pw = minOf(w, s.roomW); val ph = minOf(h, s.roomH); val gm = s.game
        return intArrayOf((gm[0] + gm[2] / 2 - pw / 2).coerceIn(0, s.roomW - pw), (gm[1] + (gm[3] * down).toInt() - ph / 2).coerceIn(0, s.roomH - ph), pw, ph)
    }
    private var busy = false; private var late = false
    /** Paints the look that is lit, and the clean game when [all] is new. */
    private fun refresh(all: Boolean = false) {
        val s = scene ?: return; val t = tile; val w = compare.width; val h = compare.height; if (w == 0 || h == 0 || closed) return
        compare.name = if (t.look == NONE && t.values.isNotEmpty()) "Changed" else if (t.kind == Kind.NEW) bars.label(t.look) else t.name
        if (all) { busy = false; paintTiles(s) }
        if (busy) { late = true; return }
        if (!plain(t) && !all) { if (compare.after === shot && shot != null) compare.invalidate(); return }
        busy = true; val values = numbers(t); val p = part(s, w, h)
        paint.work { draw ->
            try {
                val clean = if (all) draw(s, emptyMap(), p[0], p[1], p[2], p[3]) else null
                val now = if (plain(t)) draw(s, values, p[0], p[1], p[2], p[3]) else null
                val small = if (plain(t) && !all) little(draw, s, values) else null
                post { if (clean != null) compare.before = clean; if (tile === t && plain(t)) { compare.after = now; if (small != null) t.show(small) }; compare.invalidate() }
            } finally { post { busy = false; if (late) { late = false; refresh() } } }
        }
    }
    private fun little(draw: (Scene, Map<String, Float>, Int, Int, Int, Int) -> Bitmap, s: Scene, values: Map<String, Float>): Bitmap { val q = part(s, dp(98), dp(56), .45f); return draw(s, values, q[0], q[1], q[2], q[3]) }
    private fun paintTiles(s: Scene) { for (t in tiles.toList()) if (plain(t)) { val v = numbers(t); paint.work { draw -> val b = little(draw, s, v); post { t.show(b) } } } }

    private fun whole(on: Boolean) {
        if (!on) { full.visibility = View.GONE; full.setImageBitmap(null); return }
        val s = scene ?: return; val t = tile; if (full.visibility == View.VISIBLE) return
        full.visibility = View.VISIBLE
        val p = part(s, width, height)
        if (plain(t)) { val v = numbers(t); paint.work { draw -> val b = draw(s, v, p[0], p[1], p[2], p[3]); post { if (full.visibility == View.VISIBLE) full.setImageBitmap(b) } } }
        else seen(p) { b -> if (full.visibility == View.VISIBLE) full.setImageBitmap(b ?: shot) }
    }

    // ---- RetroArch's shaders are drawn by the game's own engine ------------------------

    /** What the engine draws the game with now, when it isn't what it was: a look that is tried. */
    private var tried: String? = null
    private var mirrored = fills || was != NONE && bars.plain(was)
    private val waiting = LinkedHashMap<String, String>()
    private var shot: Bitmap? = null
    private val tell = Runnable {
        val all = waiting.entries.map { "FITA_TUNE ${it.key} ${it.value}" }; waiting.clear()
        if (all.isNotEmpty()) { Commands.send(30, all.chunked(30).map { it.joinToString("\n") }); touched = true }
        if (!plain(tile)) look()
    }
    private var touched = false
    private var turn = 0

    private fun read(w: Int, h: Int): Bitmap? = runCatching { val b = picture.readBytes(); if (b.size < w * h * 4) null else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(b, 0, w * h * 4)) } }.getOrNull()
    /** The game as the engine draws it, a part of its screen. */
    private fun seen(p: IntArray, then: (Bitmap?) -> Unit) = Commands.status("FITA_PICTURE seen ${p[0]} ${p[1]} ${p[2]} ${p[3]} ${picture.path}", 4000) { s ->
        val a = s?.split(' ').orEmpty(); val b = if (a.getOrNull(1) == "seen") read(a[2].toInt(), a[3].toInt()) else null; post { if (!closed) then(b) }
    }
    private fun look() {
        val s = scene ?: return; val t = tile; val p = part(s, compare.width, compare.height)
        seen(p) { b -> if (tile === t && b != null) { shot = b; compare.after = b; compare.invalidate(); val w = minOf(dp(98), b.width); val h = minOf(dp(56), b.height); t.show(Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h)) } }
    }
    /** Lets the game itself look like the tile that is lit, where that can be seen or is the only way to see it. */
    private fun engine() {
        val t = tile; if (t.kind == Kind.MORE || closed) return
        if (plain(t) && over) return
        val now = tried ?: was
        if (plain(t) && mirrored && bars.plain(now)) { tried = t.look; for ((k, v) in mapOf("FM_COLOR" to 1f, "FM_SHADOWS" to 0f, "FM_WARM" to 0f) + numbers(t)) waiting[k] = v.toString(); removeCallbacks(tell); postDelayed(tell, 40); return }
        if (!plain(t) && bars.gl) { compare.after = null; compare.says = "Seen the next time you start a game"; compare.invalidate(); return }
        val n = ++turn; val values = LinkedHashMap(t.values); removeCallbacks(tell); waiting.clear()
        if (!plain(t)) { compare.after = null; compare.says = "Getting it…"; compare.invalidate() }
        kotlin.concurrent.thread(isDaemon = true) {
            val r = runCatching { synchronized(ONE) { bars.tryout(core, who, t.look, values) { s -> post { if (tile === t) { compare.says = s; compare.invalidate() } } } } }
            post {
                if (closed || n != turn) return@post
                r.onSuccess { f -> Commands.send("SET_SHADER ${f.path}", DRAW); tried = t.look; touched = true; mirrored = fills || plain(t); if (!plain(t)) postDelayed({ if (tile === t) look() }, 300) }
                    .onFailure { compare.says = if (it is java.io.IOException) "Getting a new shader needs the internet" else it.message ?: "It didn't work"; compare.invalidate() }
            }
        }
    }
    /** The engine draws what it drew before. */
    private fun undo() {
        if (!touched) return; touched = false
        kotlin.concurrent.thread(isDaemon = true) { val f = runCatching { bars.real(core, who, if (was == NONE && bars.tuned(who, NONE).isEmpty()) "" else was) }.getOrNull() ?: return@thread; Commands.send("SET_SHADER $f", DRAW) }
    }

    // ---- Choosing ----------------------------------------------------------------------

    private fun words(k: Slang.Knob?) {
        about.text = when {
            tile.kind == Kind.NEW -> "Keeps these settings as a look of your own, for any system."
            tile.kind == Kind.MORE -> "All of RetroArch's shaders, sorted by kind."
            k?.id == "FM_GRID" -> (Mirror.Look.entries.firstOrNull { it.name == bars.bare(tile.look) }?.about ?: "") + ". More is stronger."
            k?.id == "FM_COLOR" -> "Grey on the left, richer on the right."
            k?.id == "FM_SHADOWS" -> "Darker on the left, lighter on the right."
            k?.id == "FM_WARM" -> "Cooler on the left, warmer on the right."
            else -> ""
        }
    }
    private fun sliders(knobs: List<Slang.Knob>) {
        side.removeAllViews(); val t = tile
        tune = if (knobs.isEmpty()) null else TuneView(context, knobs, t.values.mapNotNull { (k, v) -> v.toFloatOrNull()?.let { k to it } }.toMap()) { k, v ->
            if (v == k.start) t.values.remove(k.id) else t.values[k.id] = k.says(v)
            words(k); sure = 0
            if (plain(t)) { refresh(); if (!over) engine() } else if (tried == t.look || tried == null && was == t.look) { waiting[k.id] = k.says(v); removeCallbacks(tell); postDelayed(tell, 60) }
        }.also { v -> side.addView(v, LayoutParams(-1, -1)); if (over) v.light(0) }
        words(knobs.firstOrNull())
    }
    private fun pick(t: Tile) {
        if (t.kind == Kind.NEW && tile.kind == Kind.LOOK) { val from = tile; val i = tiles.indexOf(t); val next = Tile(Kind.NEW, bars.bare(from.look)); next.values = LinkedHashMap(from.values); next.show(from.small); tiles[i] = next; choose(next, from) } else choose(t, null)
    }
    private fun choose(t: Tile, from: Tile?) {
        tile = t; sure = 0; fillRow(); go.text = named("A", when (t.kind) { Kind.NEW -> "Keep and Use"; Kind.MORE -> "See All"; else -> "Use This Look" }); drop.visibility = if (t.look in bars.yours) View.VISIBLE else View.GONE; drop.text = named("Select", "Delete")
        strip.post { strip.smoothScrollTo(maxOf(0, t.view.left - (strip.width - t.view.width) / 2), 0) }
        if (t.kind == Kind.MORE) { sliders(emptyList()); compare.after = null; compare.says = ""; compare.invalidate(); return }
        compare.says = ""; if (plain(t)) refresh() else { compare.name = t.name; if (from == null) compare.after = null; compare.invalidate() }
        if (plain(t)) sliders(Mirror.knobs(Mirror.Look.entries.first { it.name == bars.bare(t.look) }, bars.strength))
        else {
            sliders(emptyList())
            kotlin.concurrent.thread(isDaemon = true) { val k = runCatching { synchronized(ONE) { bars.knobs(t.look, fills) } }.getOrDefault(emptyList()); post { if (tile === t && !closed) sliders(k) } }
        }
        // What the game wears already needs nothing put on.
        if (from != null) Unit else if (t.look == (tried ?: was) && !(plain(t) && touched)) { if (!plain(t)) look() } else engine()
    }
    private fun step(by: Int) { val to = tiles.indexOf(tile) + by; if (to in tiles.indices) pick(tiles[to]) }
    /** From the list of all. */
    fun found(path: String) { val there = tiles.firstOrNull { it.kind == Kind.LOOK && it.look == path } ?: Tile(Kind.LOOK, path).also { tiles.add(tiles.size - 2, it) }; choose(there, null) }

    private fun scope(one: Boolean) { mine = one; scope(); note.text = if (one) "Only for ${g.title}" else "For all ${g.system.name} games" }
    private fun reset() { if (tile.kind == Kind.MORE) return; tune?.reset(); tile.values.clear(); if (plain(tile)) { refresh(); if (!over) engine() } else engine() }
    private fun drop() {
        if (tile.look !in bars.yours) return
        if (System.currentTimeMillis() - sure > 4000) { sure = System.currentTimeMillis(); drop.text = "Again to Delete"; return }
        val base = bars.bare(tile.look); bars.forget(tile.look); tiles.remove(tile); choose(tiles.first { it.look == base || base != NONE && !bars.plain(base) }, null)
    }
    private fun use() {
        if (tile.kind == Kind.MORE) { more(); return }
        val look = if (tile.kind == Kind.NEW) bars.keep(tile.look, tile.values) else tile.look
        bars.tune(if (mine) bars.mine(g) else g.system.id, look, tile.values)
        touched = false; take(look, mine); close()
    }
    fun cancel() { undo(); close() }

    private var down2 = false
    /** Triggers of a pad that only tells how far they are. */
    fun trigger(left: Float, right: Float) { compare.bare = left > .5f; val on = right > .5f; if (on != down2) { down2 = on; whole(on) } }
    fun key(e: KeyEvent) {
        val down = e.action == KeyEvent.ACTION_DOWN; val first = down && e.repeatCount == 0
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> { compare.bare = down; return }
            KeyEvent.KEYCODE_BUTTON_R2 -> { if (first) whole(true) else if (!down) whole(false); return }
        }
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) tune?.let { it.step(-1, first); words(it.knob) }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) tune?.let { it.step(1, first); words(it.knob) }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) tune?.nudge(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) tune?.nudge(1)
            KeyEvent.KEYCODE_BUTTON_L1 -> if (down) step(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) step(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) use()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_START -> if (!down) cancel()
            KeyEvent.KEYCODE_BUTTON_X -> if (!down) reset()
            KeyEvent.KEYCODE_BUTTON_Y -> if (!down) scope(!mine)
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (!down) drop()
        }
    }

    // ---- Coming and going ----------------------------------------------------------------

    /** The picture to try looks on. A core that draws on the graphics chip has none of its own: there the shader goes off for a moment. */
    private fun ask() = Commands.status("FITA_PICTURE raw 0 0 0 0 ${picture.path}", 2500) { s ->
        val a = s?.split(' ').orEmpty(); val n = a.drop(2).mapNotNull { it.toIntOrNull() }
        if (a.getOrNull(1) == "raw" && n.size == 6) { got(read(n[0], n[1]), n); return@status }
        if (a.getOrNull(1) != "hw" || n.size != 6 || n[2] < 1 || n[3] < 1) { got(null, emptyList()); return@status }
        Commands.send("SET_SHADER ", DRAW)
        Commands.status("FITA_PICTURE seen 0 0 0 0 ${picture.path}", 4000) { t ->
            val m = t?.split(' ').orEmpty().drop(2).mapNotNull { it.toIntOrNull() }
            val b = if (m.size == 6) read(m[0], m[1]) else null
            val f = runCatching { bars.real(core, who, if (was == NONE && bars.tuned(who, NONE).isEmpty()) "" else was) }.getOrNull(); if (!f.isNullOrEmpty()) Commands.send("SET_SHADER $f", DRAW)
            got(b?.let { Bitmap.createScaledBitmap(it, n[2], n[3], true) }, n)
        }
    }
    private fun got(b: Bitmap?, n: List<Int>) {
        val room = if (n.size == 6 && n[4] > 0 && n[5] > 0) n[4] to n[5] else bars.screen
        val s = runCatching { Scene(b ?: Scene.made(), room.first, room.second, bars.around(core)) }.getOrElse { Scene(Scene.made(), room.first, room.second, mapOf("FM_SHAPE" to 3f)) }
        post { if (!closed) { scene = s; if (compare.width > 0) started() } }
    }
    private var begun = false
    private fun started() { if (begun) { refresh(true); return }; begun = true; refresh(true); choose(tile, null) }

    init { gather(was); fillRow(); scope(mine); compare.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (scene != null && (r - l != or - ol || b - t != ob - ot)) post { if (!closed) started() } } }
    /** With the room there is for it. */
    fun open(w: Int, h: Int) { build(w < h * 1.15f || w < dp(540)); choose(tile, tile); ask() }
    fun end() { closed = true; paint.close(); picture.delete() }

    companion object {
        private val NONE = Mirror.Look.NONE.name
        private const val DRAW = "FITA_TUNE - 0"
        private val ONE = Any()
    }
}
