package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mussi.fita.core.Mirror
import app.mussi.fita.core.Slang
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** How a game in FITA's own player is going, in its own words (tools/retroarch/build.sh). */
private class Going(val paused: Boolean, val fast: Boolean, val slow: Boolean, val mute: Boolean, val shown: Boolean, val slot: Int, val frames: Long, val time: Long, val disc: Int, val discs: Int, val states: String) {
    companion object {
        fun of(s: String?): Going? = s?.removePrefix("FITA_GAME ")?.split(' ', limit = 11)?.takeIf { it.size == 11 && s.startsWith("FITA_GAME ") }?.let { p ->
            runCatching { Going(p[0] == "1", p[1] == "1", p[2] == "1", p[3] == "1", p[4] == "1", p[5].toInt(), p[6].toLong(), p[7].toLong(), p[8].toInt(), p[9].toInt(), p[10]) }.getOrNull()
        }
    }
}

/** The page beside a game in FITA's own player: its save states as pictures, how fast it runs, and all one would open a menu for. */
@SuppressLint("ViewConstructor")
class GamePage(context: Context, private val sleep: (() -> Unit)? = null, private val leave: (() -> Unit)? = null, private val guide: (() -> Unit)? = null) : FrameLayout(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private var hands = Executors.newSingleThreadExecutor()
    private var game: Game? = null
    private var now: Going? = null
    private var misses = 0
    /** A finger moves the pictures or a list: it isn't turning the page. */
    var held = false; private set

    private fun tinted(lit: Boolean, round: Int) = GradientDrawable().apply {
        val m = Glass.MINT; cornerRadius = dp(round).toFloat()
        setColor(if (lit) Color.argb(48, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(28, 255, 255, 255)); setStroke(maxOf(1, dp(1)), if (lit) Color.argb(170, Color.red(m), Color.green(m), Color.blue(m)) else Color.argb(46, 255, 255, 255))
    }
    /** What is for the game itself. Over the game the page goes first. */
    private fun order(vararg all: String) { if (leave == null) { Commands.send(*all); soon() } else { leave.invoke(); Commands.later(all.toList()) } }
    private fun View.pressed(does: () -> Unit) = setOnClickListener { alpha = .5f; animate().alpha(1f).setDuration(220).start(); does() }

    /** What can cost the player something takes two taps. */
    private inner class Sure(var says: String, val tell: (String, Boolean) -> Unit, val does: () -> Unit) {
        private var open = false
        private val shut = Runnable { open = false; tell(says, false) }
        fun rename(s: String) { says = s; if (!open) tell(s, false) }
        fun press() { removeCallbacks(shut); if (open) { shut.run(); does() } else { open = true; tell("Tap Again", true); postDelayed(shut, 2500) } }
    }

    private inner class Pill(glyph: Glyph, says: String, sure: Boolean, does: () -> Unit) {
        private val picture = GlyphView(context, glyph); private val word = Glass.text(context, 15f, bold = true).apply { text = says; maxLines = 1 }
        private val twice = if (sure) Sure(says, { s, lit -> word.text = s; view.background = tinted(lit, 20) }, does) else null
        val view: LinearLayout = LinearLayout(context).apply {
            gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(16), 0); background = tinted(false, 20)
            addView(picture, LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(8) }); addView(word)
        }
        init { view.pressed { if (twice != null) twice.press() else does() } }
    }

    private inner class Round(val glyph: Glyph, says: String, sure: Boolean = false, does: () -> Unit) {
        private val picture = GlyphView(context, glyph).apply { setPadding(0, 0, 0, 0) }
        private val ring = FrameLayout(context).apply { background = tinted(false, 40); addView(picture, LayoutParams(dp(24), dp(24), Gravity.CENTER)) }
        private val word = Glass.text(context, 12f, Glass.MUTED).apply { text = says; gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(4), 0, 0) }
        private val twice = if (sure) Sure(says, { s, lit -> word.text = s; set(lit) }, does) else null
        val view = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; addView(ring, LinearLayout.LayoutParams(dp(46), dp(46))); addView(word) }
        init { view.pressed { if (twice != null) twice.press() else does() } }
        /** What it says while nobody has touched it. */
        fun calm(s: String) { if (twice == null || twice.says != s) twice?.rename(s) }
        fun set(lit: Boolean, glyph: Glyph = this.glyph, says: String? = null) { ring.background = tinted(lit, 40); picture.set(glyph, if (lit) Glass.MINT else Glass.INK); if (says != null) word.text = says }
    }

    // ---- The save states -----------------------------------------------------------

    private inner class Slot(val n: Int) {
        private val picture = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        private val word = Glass.text(context, 12f, Glass.MUTED).apply { gravity = Gravity.CENTER; text = "Empty" }
        private val time = Glass.text(context, 11f, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(3), dp(4), dp(3)); setBackgroundColor(Color.argb(150, 0, 0, 0)); visibility = View.GONE; maxLines = 1 }
        private var seen = 0L
        var full = false; private set
        val view = FrameLayout(context).apply {
            setPadding(dp(2), dp(2), dp(2), dp(2))
            addView(picture, LayoutParams(-1, -1)); addView(word, LayoutParams(-2, -2, Gravity.CENTER)); addView(time, LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(Glass.text(context, 11f, bold = true).apply { text = "$n"; gravity = Gravity.CENTER; background = GradientDrawable().apply { cornerRadius = dp(9).toFloat(); setColor(Color.argb(170, 0, 0, 0)) } }, LayoutParams(dp(18), dp(18)).apply { setMargins(dp(4), dp(4), 0, 0) })
            setOnClickListener { take(n) }
        }
        fun lit(on: Boolean) { view.background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(Color.argb(60, 0, 0, 0)); setStroke(dp(if (on) 2 else 1), if (on) Glass.MINT else Color.argb(60, 255, 255, 255)) } }
        /** Not on the main thread. RetroArch keeps number 0 without its number. */
        fun look(states: String) {
            val f = File(states + if (n == 0) "" else "$n"); val p = File(f.path + ".png")
            val at = if (f.isFile) f.lastModified() else 0L; val mark = at * 31 + p.lastModified()
            if (mark == seen && at != 0L || at == 0L && seen == 0L) return
            val b: Bitmap? = if (at != 0L && p.isFile) runCatching { BitmapFactory.decodeFile(p.path, BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(p.path, this); inSampleSize = maxOf(1, outWidth / 320); inJustDecodeBounds = false }) }.getOrNull() else null
            post {
                seen = if (at == 0L) 0L else if (b == null) 1L else mark; full = at != 0L
                picture.setImageBitmap(b); word.visibility = if (b == null) View.VISIBLE else View.GONE; word.text = if (full) "Saved" else "Empty"
                time.visibility = if (full) View.VISIBLE else View.GONE
                if (full) time.text = (if (System.currentTimeMillis() - at < 20 * 3600_000L) DateFormat.getTimeInstance(DateFormat.SHORT) else DateFormat.getDateInstance(DateFormat.SHORT)).format(Date(at))
            }
        }
        fun forget() { seen = 0; full = false; picture.setImageBitmap(null); word.visibility = View.VISIBLE; word.text = "Empty"; time.visibility = View.GONE }
    }
    private val slots = (0..9).map(::Slot)
    private var slot = -1
    private val strip = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(LinearLayout(context).apply { for (s in slots) { s.lit(false); addView(s.view, LinearLayout.LayoutParams(dp(132), dp(92)).apply { rightMargin = dp(8) }) } }) }
    private fun take(n: Int) { Commands.send("FITA_SLOT $n"); pick(n) }
    private fun pick(n: Int) { if (n == slot) return; slot = n; for (s in slots) s.lit(s.n == n) }

    // ---- The page -----------------------------------------------------------------

    private val title = Glass.text(context, 19f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val line = Glass.text(context, 12f, Glass.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0) }
    private val fps = Glass.text(context, 17f, Glass.MINT, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0) }
    private val says = Glass.text(context, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(8), 0, dp(4), 0) }
    private val hush = Runnable { says.text = "" }
    private fun say(s: String) { says.text = s; removeCallbacks(hush); postDelayed(hush, 4000) }

    private val pause = Round(Glyph.PAUSE, "Pause") { leave?.invoke() ?: run { Commands.send("PAUSE_TOGGLE"); soon() } }
    /** What is lit first over a game: nothing is lost with it. */
    val first: View get() = pause.view
    private val fast = Round(Glyph.FAST, "Fast") { order("FAST_FORWARD") }
    private val slow = Round(Glyph.SLOW, "Slow") { order("SLOWMOTION") }
    private val mute = Round(Glyph.MUTED, "Mute") { Commands.send("MUTE"); soon() }
    private val shader = Round(Glyph.LINES, "Shader") { shaders(true) }
    private val shown = Round(Glyph.FPS, "FPS on Top") { Commands.send("FPS_TOGGLE"); soon() }
    private val shot = Round(Glyph.SHUTTER, "Screenshot") { Commands.send("SCREENSHOT"); say("Saved in RetroArch's screenshots folder") }
    private val dark = Round(Glyph.MOON, "Sleep Screen") { sleep?.invoke() }
    private val book = Round(Glyph.BOOK, "Guide") { guide?.invoke() }
    /** The next one, and after the last the first again. The lid is open for a moment, as a console's would be. */
    private val disc = Round(Glyph.DISC, "Disc", sure = true) {
        val g = now
        if (g != null && g.discs > 1) { leave?.invoke(); if (leave != null) Commands.later(emptyList()); Commands.send(400, listOf("DISK_EJECT_TOGGLE") + (if (g.disc < g.discs - 1) listOf("DISK_NEXT") else List(g.discs - 1) { "DISK_PREV" }) + "DISK_EJECT_TOGGLE"); say("Disc ${(g.disc + 1) % g.discs + 1} is in") }
    }.apply { view.visibility = View.GONE }
    private val menu = Round(Glyph.ROWS, "Menu") { order("FITA_MENU") }
    private val again = Round(Glyph.AGAIN, "Restart", sure = true) { order("RESET") }
    private val save = Pill(Glyph.SAVE, "Save", false) { val s = slots.getOrNull(slot); Commands.send("FITA_SLOT ${maxOf(slot, 0)}", "SAVE_STATE"); say("Saved to ${s?.n ?: 0}"); postDelayed({ read() }, 900) }
    private val load = Pill(Glyph.LOAD, "Load", true) { val s = slots.getOrNull(slot); if (s?.full != true) say("There's nothing in ${s?.n ?: 0} yet") else { order("FITA_SLOT ${s.n}", "LOAD_STATE"); say("Loaded ${s.n}") } }
    private val quit = Pill(Glyph.LEAVE, "Quit", true) { order("QUIT", "QUIT", "QUIT") }

    private val page = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(line) }, LinearLayout.LayoutParams(0, -2, 1f)); addView(fps); addView(quit.view, LinearLayout.LayoutParams(-2, dp(38)))
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        addView(strip)
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(save.view, LinearLayout.LayoutParams(-2, dp(40)).apply { rightMargin = dp(10) }); addView(load.view, LinearLayout.LayoutParams(-2, dp(40))); addView(says, LinearLayout.LayoutParams(0, dp(40), 1f)) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(10) })
        for (some in listOf(listOf(pause, fast, slow, mute, again), listOfNotNull(disc, shader, shown, shot, if (sleep != null) dark else null, if (guide != null) book else null, menu))) addView(LinearLayout(context).apply { for (b in some) addView(b.view, LinearLayout.LayoutParams(0, -2, 1f)) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }
    private val scroll = ScrollView(context).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; addView(page) }

    init { addView(scroll, LayoutParams(-1, -1)) }

    /** What is under the finger moves with it. The page is turned beside it. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { val at = IntArray(2); val me = IntArray(2); strip.getLocationOnScreen(at); getLocationOnScreen(me); val y = e.y + me[1] - at[1]; held = list != null || y >= 0 && y < strip.height }
        return super.dispatchTouchEvent(e)
    }

    // ---- Shaders ------------------------------------------------------------------

    private val bars by lazy { Bars(context) }
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private var chosen: String get() = prefs.getString("shader.${game?.system?.id}", "").orEmpty(); set(v) = prefs.edit().putString("shader.${game?.system?.id}", v).apply()
    private val core get() = game?.let { Emulators.chosen(context, it.system.id)?.core }
    /** With the black bars filled the shader is a part of that, and goes on the game only. */
    private val worn: String get() = if (bars.fills(core)) bars.look(game!!.system.id).let { if (it == NONE) "" else it } else chosen
    private var list: View? = null
    private var kind = ""
    private var getting = false
    /** 1 is the list of shaders, 2 the settings of one. */
    var deep = 0; private set
    /** One step back. False: this was the first page. */
    fun back(): Boolean { if (deep == 0) return false; shaders(deep == 2); return true }
    private var listed = ""

    private fun shaders(on: Boolean) {
        val were = list?.findViewWithTag<View>("rows")?.scrollY ?: 0
        list?.let { removeView(it) }; list = null; scroll.visibility = if (on) View.GONE else View.VISIBLE; deep = if (on) 1 else 0
        if (!on) return
        val first = listOf("handheld", "crt", "scanlines")
        val groups = bars.shaders.groupBy { it.substringBefore('/', "misc") }.toList().sortedBy { (k, _) -> first.indexOf(k).let { if (it < 0) 9 else it } }
        val recent = bars.recent; val fills = bars.fills(core); val worn = this.worn
        if (kind == LOOKS && !fills) kind = ""
        if (kind.isEmpty() || kind == RECENT && recent.isEmpty()) kind = if (recent.isEmpty()) "handheld" else RECENT
        fun chip(says: String, lit: Boolean, does: () -> Unit) = Glass.text(context, 14f, bold = true).apply { text = says; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0); background = tinted(lit, 20); setTextColor(if (lit) Glass.MINT else Glass.INK); pressed(does) }
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun row(says: String, on: Boolean, does: () -> Unit) = rows.addView(Glass.text(context, 16f, if (on) Glass.MINT else Glass.INK).apply { text = if (on) "✓  $says" else says; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(10), 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; pressed(does) }, LinearLayout.LayoutParams(-1, dp(42)))
        row("Off", worn.isEmpty()) { wear("") }
        if (kind == LOOKS) for (l in Mirror.Look.entries) { if (l != Mirror.Look.NONE) row(l.label, l.name == worn) { wear(l.name) } }
        else for (p in if (kind == RECENT) recent else groups.firstOrNull { it.first == kind }?.second.orEmpty()) row(bars.label(p), p == worn) { wear(p) }
        val chips = LinearLayout(context).apply {
            fun add(v: View) = addView(v, LinearLayout.LayoutParams(-2, dp(38)).apply { rightMargin = dp(8) })
            if (recent.isNotEmpty()) add(chip("Recent", kind == RECENT) { kind = RECENT; shaders(true) })
            if (fills) add(chip("FITA's Looks", kind == LOOKS) { kind = LOOKS; shaders(true) })
            for ((k, all) in groups) add(chip(Slang.kind(all.firstOrNull { '/' in it } ?: all.first()), kind == k) { kind = k; shaders(true) })
        }
        list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(chip("‹  Back", false) { shaders(false) }, LinearLayout.LayoutParams(-2, dp(38)).apply { rightMargin = dp(12) }); addView(Glass.text(context, 13f, Glass.MUTED).apply { text = "For ${game?.system?.name}. It's seen at once, and kept."; tag = "says"; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                if (fills || worn.isNotEmpty()) addView(chip("Fine-Tune", false) { tuning() }, LinearLayout.LayoutParams(-2, dp(38)).apply { leftMargin = dp(8) }) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chips); post { (0 until chips.childCount).map(chips::getChildAt).firstOrNull { (it as android.widget.TextView).currentTextColor == Glass.MINT }?.let { scrollTo(maxOf(0, it.left - dp(40)), 0) } } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            addView(ScrollView(context).apply { tag = "rows"; if (listed == kind) post { scrollTo(0, were) }; listed = kind; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(20)); addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }.also { this@GamePage.addView(it, LayoutParams(-1, -1)) }
    }
    /** The chosen shader's settings. The game beside it changes while a finger moves one. */
    private fun tuning() {
        val g = game ?: return; val c = core; val fills = bars.fills(c); val look = if (fills) bars.look(g.system.id) else chosen; if (getting || look.isEmpty()) return
        getting = true; note("Reading its settings…")
        work {
            val r = runCatching { bars.knobs(look, fills) }
            post {
                getting = false; if (list == null || game != g) return@post
                r.onFailure { note(if (it is java.io.IOException) "Getting its settings needs the internet." else it.message ?: "Its settings can't be read.") }
                    .onSuccess { knobs -> if (knobs.isEmpty()) note("This shader has nothing to fine-tune.") else tuning(g, look, knobs) }
            }
        }
    }
    private fun tuning(g: Game, look: String, knobs: List<Slang.Knob>) {
        val c = core; val fills = bars.fills(c)
        val system = g.system.id; val now = LinkedHashMap(bars.tuned(system, look)); val moved = LinkedHashMap<String, String>()
        fun tell(all: Map<String, String>) = Commands.send(30, all.entries.chunked(30).map { some -> some.joinToString("\n") { "FITA_TUNE ${it.key} ${it.value}" } })
        // A finger is faster than the game's pictures.
        val soon = Runnable { tell(moved); moved.clear() }
        val view = TuneView(context, knobs, now.mapNotNull { (k, v) -> v.toFloatOrNull()?.let { k to it } }.toMap()) { k, v ->
            if (v == k.start) now.remove(k.id) else now[k.id] = k.says(v)
            bars.tune(system, look, now); if (moved.isEmpty()) postDelayed(soon, 40); moved[k.id] = k.says(v)
        }
        val before = knobs.associate { it.id to it.start.toString() }
        fun chip(says: String) = Glass.text(context, 14f, bold = true).apply { text = says; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0); background = tinted(false, 20) }
        list?.let { removeView(it) }; deep = 2
        list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(chip("‹  Back").apply { pressed { shaders(true) } }, LinearLayout.LayoutParams(-2, dp(38)).apply { rightMargin = dp(12) })
                addView(Glass.text(context, 15f, bold = true).apply { text = if (look == NONE) "Fine-Tune" else bars.label(look); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(chip("Hold: Before").apply {
                    isClickable = true
                    setOnTouchListener { v, e ->
                        when (e.actionMasked) {
                            MotionEvent.ACTION_DOWN -> { v.background = tinted(true, 20); tell(before.filterKeys { it in now }) }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.background = tinted(false, 20); tell(now) }
                        }
                        true
                    }
                }, LinearLayout.LayoutParams(-2, dp(38)).apply { leftMargin = dp(8) })
                addView(chip("Reset").apply { pressed { tell(before.filterKeys { it in now }); now.clear(); bars.tune(system, look, now); view.reset() } }, LinearLayout.LayoutParams(-2, dp(38)).apply { leftMargin = dp(8) })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
            // The engine reads its preset again when its window comes back: what was moved has to be in it.
            val were = LinkedHashMap(now)
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { if (now != were) kotlin.concurrent.thread(isDaemon = true) { runCatching { if (fills) c?.let { bars.dress(it, system) } else bars.drawn(system, look) } } }
            })
        }.also { this@GamePage.addView(it, LayoutParams(-1, -1)) }
    }
    private fun note(s: String) { (list?.findViewWithTag<View>("says") as? android.widget.TextView)?.text = s }

    private fun wear(path: String) {
        if (getting) return
        val g = game ?: return; val c = core
        if (c != null && bars.fills(c)) {
            val look = path.ifEmpty { NONE }; val type = if (prefs.getString("driver", null) == "gl") "glslp" else "slangp"
            getting = true; note("Getting it…")
            work {
                val r = runCatching { bars.wear(c, g.system.id, look, type) { s -> post { note(s) } } }
                post {
                    getting = false
                    r.onSuccess { f ->
                        // Kept for when the bars are black again, too.
                        if (path.isEmpty() || !bars.plain(path)) prefs.edit().putString("shader.${g.system.id}", path).apply()
                        // The gl driver can't draw RetroArch's shaders: the game gets another one when it starts.
                        val later = type == "glslp" && !bars.plain(look)
                        if (!later) Commands.send("SET_SHADER ${f.path}", DRAW)
                        if (list != null) { shaders(true); if (later) note("You'll see it the next time you start a game.") }
                    }.onFailure { note(if (it is java.io.IOException) "Getting a new shader needs the internet." else it.message ?: "It didn't work.") }
                }
            }
            return
        }
        if (path.isEmpty()) { chosen = ""; Commands.send("SET_SHADER ", DRAW); shaders(true); return }
        getting = true; note("Getting it…")
        work {
            val r = runCatching { bars.fetch(path) { s -> post { note(s) } }; bars.drawn(g.system.id, path).also { check(it.isFile) { "This shader can't be had right now." } } }
            post {
                getting = false
                r.onSuccess { f -> chosen = path; bars.tried(path); Commands.send("SET_SHADER ${f.path}", DRAW); if (list != null) shaders(true) }.onFailure { note(if (it is java.io.IOException) "Getting a new shader needs the internet." else it.message ?: "It didn't work.") }
            }
        }
    }

    // ---- Looking after it ----------------------------------------------------------

    private fun work(job: () -> Unit) { runCatching { hands.execute { runCatching(job) } } }
    private fun soon() { postDelayed({ read() }, 160) }
    private val look = object : Runnable { override fun run() { read(); postDelayed(this, 1000) } }
    /** How many pictures there were, and when: from two answers comes how fast it is. */
    private var before: Going? = null

    private fun read() = Commands.status("FITA_GAME") { s ->
        val g = Going.of(s); if (g != null) work { for (x in slots) x.look(g.states) }
        post { if (game != null && isAttachedToWindow) heard(g) }
    }

    private fun heard(g: Going?) {
        if (g == null) { if (++misses >= 3) { fps.text = ""; say("The game doesn't answer.") }; if (misses == 3) Record.note("The built-in player doesn't answer: ${Commands.why}"); return }
        misses = 0; now = g
        val b = before
        if (b == null || g.frames < b.frames || g.time <= b.time) before = g
        else if (g.time - b.time > 700_000) { val n = ((g.frames - b.frames) * 1e6 / (g.time - b.time)).roundToInt(); before = g; fps.text = if (g.paused) "Paused" else "$n fps" }
        pause.set(g.paused, if (g.paused) Glyph.PLAY else Glyph.PAUSE, if (g.paused) "Go On" else "Pause")
        fast.set(g.fast); slow.set(g.slow); mute.set(g.mute); shown.set(g.shown); shader.set(worn.isNotEmpty())
        disc.view.visibility = if (g.discs > 1) View.VISIBLE else View.GONE; if (g.discs > 1) disc.calm("Disc ${g.disc + 1} of ${g.discs}")
        val first = slot < 0; pick(g.slot.coerceIn(0, 9)); if (first && slot > 1) strip.post { strip.scrollTo((slot - 1) * dp(140), 0) }
    }

    /** The page for [g]'s game, or away with it. */
    fun show(g: Game?) {
        removeCallbacks(look); held = false
        if (g == null) { game = null; visibility = View.GONE; if (list != null) shaders(false); return }
        if (hands.isShutdown) hands = Executors.newSingleThreadExecutor()
        if (title.text.toString() != g.title) { slot = -1; for (s in slots) s.forget() }
        game = g; misses = 0; before = null; fps.text = ""; visibility = View.VISIBLE
        title.text = g.title; line.text = listOfNotNull(g.system.name, Emulators.chosen(context, g.system.id)?.name?.substringBefore(" (")).joinToString("  ·  ")
        post(look)
    }
    override fun onDetachedFromWindow() { removeCallbacks(look); hands.shutdown(); super.onDetachedFromWindow() }

    companion object {
        private const val RECENT = "recent"; private const val LOOKS = "fita"
        /** No setting is called so: a game that is held is only drawn again. */
        private const val DRAW = "FITA_TUNE - 0"
        private val NONE = Mirror.Look.NONE.name
        /** The shader chosen for a system is put on when its game has come up. */
        fun dress(c: Context, system: String) {
            val prefs = c.getSharedPreferences("player", Context.MODE_PRIVATE); val bars = Bars(c); val fills = bars.fills(Emulators.chosen(c, system)?.core)
            prefs.edit().putString("driver", bars.driver.value.takeIf { fills && !bars.plain(bars.look(system)) } ?: Player.driver(c)).apply()
            // RetroArch puts that one on by itself, and another would take its place.
            if (fills) return
            val p = prefs.getString("shader.$system", "").orEmpty(); if (p.isEmpty()) return
            kotlin.concurrent.thread(isDaemon = true, name = "fita-shader") {
                val f = runCatching { bars.drawn(system, p) }.getOrDefault(bars.file(p)); if (!f.isFile) return@thread
                var up = false
                for (n in 0 until 40) { Thread.sleep(500); val done = java.util.concurrent.CountDownLatch(1); Commands.status { up = it != null && "CONTENTLESS" !in it; done.countDown() }; done.await(); if (up) break }
                if (up) { Thread.sleep(400); Commands.send("SET_SHADER ${f.path}") }
            }
        }
    }
}
