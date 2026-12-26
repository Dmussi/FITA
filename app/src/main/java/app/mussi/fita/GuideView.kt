package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.mussi.fita.core.GuideSites
import app.mussi.fita.core.Guides
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.Executors

/**
 * A game's guide, to read while you play. The last one read opens where it
 * was left, without the internet. A game with none starts by finding one: the
 * guide opened on GameFAQs is kept, all its pages, and reads as one.
 *
 * Touch and FITA's own keys only: Android's keyboard would take the buttons
 * away from the game.
 */
@SuppressLint("ViewConstructor")
class GuideView(context: Context, val game: Game, private val done: () -> Unit) : LinearLayout(context) {
    private enum class Mode { READING, FINDING, LIST }

    private val dp = { v: Int -> Glass.dp(context, v) }
    private val prefs = context.getSharedPreferences("fita", Context.MODE_PRIVATE)
    private val shelf = GuideShelf(context, game)
    private val files = Executors.newSingleThreadExecutor()
    private var mode = Mode.LIST
    private var reading: Guide? = null
    private var headings: List<Guides.Heading> = emptyList()
    private var gone = false

    private val title = Glass.text(context, 17f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; text = game.title }
    private val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val says = Glass.text(context, 13f, Glass.MUTED).apply { setPadding(dp(6), dp(4), dp(6), dp(8)); maxLines = 2 }
    private val stage = FrameLayout(context)
    private val rows = LinearLayout(context).apply { orientation = VERTICAL; setPadding(0, dp(4), 0, dp(20)) }
    private val list = ScrollView(context).apply { addView(rows); setBackgroundColor(PAPER) }
    private val keys = Keys(context)
    private var page: Page? = null
    /** The title, the buttons and what FITA says. Gone while a guide is read. */
    private val top = LinearLayout(context).apply { orientation = VERTICAL }
    /** What is left of them then: one button, which goes away while you scroll on. */
    private val dot = Glass.text(context, 20f).apply {
        text = "☰"; gravity = Gravity.CENTER; background = Glass.panel(context, 26); setOnClickListener { menu(true) }
    }
    private val whisper = Glass.text(context, 14f).apply { gravity = Gravity.CENTER; background = Glass.panel(context, 18); setPadding(dp(18), dp(11), dp(18), dp(11)); maxLines = 2 }
    private val menu = FrameLayout(context).apply { setBackgroundColor(Color.argb(130, 0, 0, 0)); visibility = View.GONE; setOnClickListener { menu(false) } }
    private val full get() = mode == Mode.READING && buttons.childCount == 0

    init {
        orientation = VERTICAL
        setBackgroundColor(PAPER)
        top.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(pill("✕") { done() })
            addView(title, LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        })
        top.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(buttons) }, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        top.addView(says)
        addView(top, LayoutParams(-1, -2))
        addView(stage, LayoutParams(-1, 0, 1f))
        addView(keys, LayoutParams(-1, -2))
        stage.addView(list, FrameLayout.LayoutParams(-1, -1))
        stage.addView(dot, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(14), dp(14)) })
        stage.addView(whisper, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(18) })
        stage.addView(menu, FrameLayout.LayoutParams(-1, -1))
        whisper.alpha = 0f
        keys.visibility = View.GONE
        val last = shelf.all().firstOrNull()
        if (last != null) read(last) else find(GuideSites.gameFaqs(game.title, game.system.name), pick = true)
    }

    private fun pill(name: String, act: () -> Unit) = Glass.text(context, 14f).apply {
        text = name; gravity = Gravity.CENTER; minHeight = dp(40); minWidth = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        background = Glass.pill(context, true)
        setOnClickListener { act() }
    }

    private fun mode(next: Mode, vararg actions: Pair<String, () -> Unit>) {
        mode = next
        list.visibility = if (next == Mode.LIST) View.VISIBLE else View.GONE
        page?.visibility = if (next == Mode.LIST) View.GONE else View.VISIBLE
        keys.visibility = View.GONE
        buttons.removeAllViews()
        for ((name, act) in actions) buttons.addView(pill(name, act), LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        menu(false)
        top.visibility = if (full) View.GONE else View.VISIBLE
        dot(full)
        if (full) setPadding(0, 0, 0, 0) else setPadding(dp(12), dp(10), dp(12), 0)
    }

    private fun dot(on: Boolean) {
        val show = on && full && list.visibility != View.VISIBLE
        dot.visibility = if (full) View.VISIBLE else View.GONE
        dot.isClickable = show
        dot.animate().alpha(if (show) .85f else 0f).setDuration(160).start()
    }

    /** A word over a guide that has the whole screen. */
    private fun whisper(what: String) {
        whisper.text = what
        whisper.animate().cancel(); whisper.alpha = 1f
        whisper.animate().alpha(0f).setStartDelay(1800).setDuration(400).start()
    }

    /** Everything else there is to do with a guide, behind the one button. */
    private fun menu(open: Boolean) {
        menu.removeAllViews()
        menu.visibility = if (open) View.VISIBLE else View.GONE
        if (!open) return
        val panel = LinearLayout(context).apply { orientation = VERTICAL; background = Glass.panel(context); setPadding(dp(14), dp(16), dp(14), dp(12)); isClickable = true }
        panel.addView(Glass.text(context, 17f, bold = true).apply { text = reading?.title ?: game.title; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(14), 0, dp(14), dp(10)) })
        fun line(name: String, act: () -> Unit) = panel.addView(Glass.text(context, 17f).apply {
            text = name; gravity = Gravity.CENTER_VERTICAL; minHeight = dp(50); setPadding(dp(14), 0, dp(14), 0); setOnClickListener { menu(false); act() }
        }, LayoutParams(-1, -2))
        line("Contents", ::contents)
        line("Find in This Guide", ::search)
        panel.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(4), dp(8), dp(4))
            val now = Glass.text(context, 15f, Glass.MUTED).apply { gravity = Gravity.CENTER; text = "${prefs.getInt("guide size", 100)}%" }
            // The menu stays, to see the size change behind it.
            fun change(by: Int) { size(by); now.text = "${prefs.getInt("guide size", 100)}%" }
            addView(Glass.text(context, 17f).apply { text = "Text Size" }, LayoutParams(0, -2, 1f))
            addView(pill("A−") { change(-10) }); addView(now, LayoutParams(dp(62), -2)); addView(pill("A+") { change(10) })
        }, LayoutParams(-1, -2))
        line("All Guides", ::guides)
        line("Close the Guide") { done() }
        menu.addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(panel) }, FrameLayout.LayoutParams(minOf(dp(380), maxOf(dp(260), width - dp(40))), -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(dp(14), dp(14), dp(14), dp(14)) })
        menu.bringToFront()
    }

    // ---- Reading ---------------------------------------------------------

    private fun read(guide: Guide) {
        settle()
        saving = null
        reading = guide
        fresh(sites = false)
        mode(Mode.READING)
        whisper("Opening…")
        work({ shelf.mark(guide, guide.place)
            val text = shelf.text(guide)
            (if (guide.kind == "plain") Guides.plain(text) else Guides.web(text)).let { it to Guides.document(it) } }) { made ->
            if (reading !== guide) return@work
            val (parts, html) = made.getOrElse { says.text = "This guide's file is gone. Find it again."; guides(); return@work }
            headings = parts.headings
            whisper(guide.title)
            page?.back = guide.place
            page?.loadDataWithBaseURL(guide.from, html, "text/html", "utf-8", null)
        }
    }

    /** Remembers the place in the guide now open. */
    private fun settle() {
        val g = reading ?: return
        val at = page?.place() ?: return
        reading = null
        runCatching { files.execute { runCatching { shelf.mark(g, at) } } }
    }

    private fun size(by: Int) {
        val next = (prefs.getInt("guide size", 100) + by).coerceIn(60, 240)
        prefs.edit().putInt("guide size", next).apply()
        page?.apply { back = place(); settings.textZoom = next; postDelayed({ settle() }, 250) }
    }

    private fun contents() {
        if (headings.isEmpty()) { whisper("This guide has no sections. Try Find."); return }
        rows.removeAllViews()
        row("‹  Back to the Guide") { list.visibility = View.GONE; dot(true) }
        for (h in headings) row(h.title, null, (h.level - 1).coerceIn(0, 3) * 14) {
            list.visibility = View.GONE; dot(true)
            page?.evaluateJavascript("document.getElementById('${h.id}').scrollIntoView()", null)
        }
        list.scrollTo(0, 0); list.visibility = View.VISIBLE; dot(false)
    }

    private fun search() {
        keys.ask("Find in this guide") { word ->
            page?.setFindListener { at, of, over -> if (over) says.text = if (of == 0) "“$word” isn't in this guide." else "“$word”: ${at + 1} of $of" }
            page?.findAllAsync(word)
            mode(Mode.READING, "‹ Before" to { page?.findNext(false); Unit }, "Next ›" to { page?.findNext(true); Unit }, "New Search" to ::search, "Done" to {
                page?.clearMatches(); mode(Mode.READING)
            })
        }
    }

    // ---- This game's guides ------------------------------------------------

    private fun guides() {
        val last = reading
        settle()
        saving = null
        page?.stopLoading()
        mode(Mode.LIST)
        rows.removeAllViews()
        // The place just left is written first.
        work({ shelf.all() }) { found ->
            if (mode != Mode.LIST) return@work
            val all = found.getOrDefault(emptyList())
            says.text = if (all.isEmpty()) "No guides kept for this game yet." else "Kept on this device. Tap one to read it."
            for (g in all) row(g.title, if (last?.id == g.id) "${(g.place * 100).toInt()}% read" else null, 0, { work({ shelf.remove(g) }) { guides() } }) { read(g) }
            row("Find on GameFAQs", "Opens the first guide") { find(GuideSites.gameFaqs(game.title, game.system.name), pick = true) }
            row("Find on Neoseeker") { find(GuideSites.neoseeker(game.title, game.system.name)) }
            row("Search the web") { keys.ask("Search the web", "${GuideSites.words(game.title)} guide") { find(GuideSites.web(it)) } }
        }
    }

    private fun row(name: String, value: String? = null, indent: Int = 0, remove: (() -> Unit)? = null, act: () -> Unit) {
        rows.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14 + indent), dp(6), dp(8), dp(6)); minimumHeight = dp(48)
            background = Glass.pill(context, false)
            setOnClickListener { act() }
            addView(Glass.text(context, 16f).apply { text = name; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, LayoutParams(0, -2, 1f))
            if (value != null) addView(Glass.text(context, 13f, Glass.MUTED).apply { text = value; setPadding(dp(8), 0, dp(8), 0) })
            if (remove != null) addView(pill("Remove") {}.apply {
                // Twice, so a stray finger loses nothing.
                setOnClickListener { if (text == "Sure?") remove() else text = "Sure?" }
            })
        }, LayoutParams(-1, -2))
    }

    // ---- Finding one ---------------------------------------------------------

    /** A guide being kept, page after page. */
    private class Saving(val first: String, val title: String) { var kind = ""; val text = StringBuilder(); var pages = 0; val seen = hashSetOf(first)
        /** Its next page is on its way. A page can say twice that it is there. */
        var waits = false }
    private var saving: Saving? = null
    private var picks = false
    private var failed = false

    private fun find(address: String, pick: Boolean = false) {
        settle()
        saving = null; picks = pick; failed = false
        fresh(sites = true)
        mode(Mode.FINDING, "‹ Back" to { saving = null; picks = false; page?.goBack(); Unit }, "Keep This Page" to { keep() }, "All Guides" to ::guides)
        says.text = "Looking for guides…"
        page?.loadUrl(address)
    }

    private fun loaded(address: String) {
        if (mode != Mode.FINDING) return
        saving?.let { if (it.waits) { it.waits = false; take() }; return }
        if (failed) return
        when (GuideSites.place(address)) {
            GuideSites.Place.GUIDE -> { picks = false; keep() }
            GuideSites.Place.LIST -> {
                says.text = "Tap a guide. It's kept for this game."
                if (picks) { picks = false; page?.evaluateJavascript(GuideSites.FIRST) { r ->
                    val first = word(r)
                    if (mode == Mode.FINDING && GuideSites.place(first) == GuideSites.Place.GUIDE) page?.loadUrl(first)
                } }
            }
            GuideSites.Place.GAME -> if (picks) page?.loadUrl(GuideSites.listOf(address)) else says.text = "Open its guides, and tap one."
            GuideSites.Place.ELSEWHERE -> says.text = "Open a guide, then tap Keep This Page."
        }
    }

    private fun word(json: String?) = runCatching { JSONTokener(json).nextValue() as? String }.getOrNull().orEmpty()

    private fun keep() {
        val at = page?.url
        if (!GuideSites.isWeb(at)) { says.text = "Open a guide first."; return }
        saving = Saving(at!!, page?.title.orEmpty().removeSuffix(" - GameFAQs").trim())
        says.text = "Keeping this guide…"
        take()
    }

    private fun take() {
        val s = saving ?: return
        page?.evaluateJavascript(GuideSites.READ) { r ->
            if (saving !== s) return@evaluateJavascript
            val got = runCatching { JSONObject(word(r)) }.getOrNull()
            val kind = got?.optString("kind").orEmpty(); val text = got?.optString("text").orEmpty()
            if (text.isNotBlank() && (s.kind.isEmpty() || s.kind == kind)) {
                if (s.pages++ > 0) s.text.append(if (kind == "plain") "\n\n" else "\n<hr>\n")
                s.kind = kind; s.text.append(text)
            }
            val next = got?.optString("next").orEmpty()
            if (s.pages in 1 until PAGES && next.isNotEmpty() && GuideSites.sameGuide(s.first, next) && s.seen.add(next)) {
                says.text = "Keeping this guide: page ${s.pages + 1}…"
                // At a reader's pace: these sites are someone's work.
                postDelayed({ if (saving === s) { s.waits = true; page?.loadUrl(next) } }, 700)
                return@evaluateJavascript
            }
            if (s.text.length < 400) { saving = null; says.text = "This page can't be kept as a guide. You can still read it here."; return@evaluateJavascript }
            work({ shelf.add(s.title, s.first, s.kind, s.text.toString()) }) { made ->
                made.onSuccess { if (mode == Mode.FINDING) read(it) }.onFailure { saving = null; says.text = "The guide couldn't be saved. Is the storage full?" }
            }
        }
    }

    // ---- The page ------------------------------------------------------------

    /** A web view that knows how far down it is, and goes back there. */
    private class Page(context: Context) : WebView(context) {
        var back = -1f
        /** Scrolled: true towards the end. */
        var onRoll: (Boolean) -> Unit = {}
        override fun onScrollChanged(l: Int, t: Int, oldL: Int, oldT: Int) { super.onScrollChanged(l, t, oldL, oldT); if (kotlin.math.abs(t - oldT) > 6) onRoll(t > oldT) }
        private fun room() = computeVerticalScrollRange() - height
        fun place() = if (back >= 0f) back else if (room() <= 0) 0f else (scrollY / room().toFloat()).coerceIn(0f, 1f)
        /** Tries again while the page is still being laid out. */
        fun settle(tries: Int = 12) {
            if (back < 0f) return
            if (room() > 0 || back == 0f || tries == 0) { scrollTo(0, (back * maxOf(0, room())).toInt()); back = -1f }
            else postDelayed({ settle(tries - 1) }, 120)
        }
    }

    /** A new page each time: a website's never shares one with a kept guide. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun fresh(sites: Boolean) {
        drop()
        page = Page(context).apply {
            setBackgroundColor(if (sites) Color.WHITE else PAPER)
            settings.apply {
                // In a kept guide this runs FITA's jumps only: the page itself
                // forbids every script it holds (Guides.ALLOWED).
                javaScriptEnabled = true
                domStorageEnabled = sites
                allowFileAccess = false; allowContentAccess = false
                builtInZoomControls = true; displayZoomControls = false
                textZoom = if (sites) 100 else prefs.getInt("guide size", 100)
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                    if (view !== page || !GuideSites.isWeb(r.url.toString())) return true
                    if (sites) return false
                    // A link in a kept guide: on the web, with the guide kept.
                    val to = r.url.toString()
                    post { find(to) }
                    return true
                }
                override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) { if (view === page) failed = false }
                override fun onPageFinished(view: WebView, url: String) {
                    if (view !== page) return
                    if (sites) loaded(url) else view.postDelayed({ (view as Page).settle() }, 80)
                }
                override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (view === page && sites && r.isForMainFrame) { saving = null; failed = true; says.text = "The page didn't open. Is there internet?" }
                }
                override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean {
                    // A big game needed the memory. FITA stays, and so does the guide.
                    if (view === page) { drop(); saving = null; post { if (!gone) { guides(); says.text = "The guide was closed to make room for the game." } } }
                    return true
                }
            }
        }
        if (!sites) page?.let { p ->
            p.onRoll = { on -> dot(!on) }
            // A tap on the text brings the button back.
            val taps = android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() { override fun onSingleTapUp(e: android.view.MotionEvent): Boolean { dot(true); return false } })
            @SuppressLint("ClickableViewAccessibility") p.setOnTouchListener { _, e -> taps.onTouchEvent(e); false }
        }
        stage.addView(page, 0, FrameLayout.LayoutParams(-1, -1))
    }

    private fun drop() { page?.let { stage.removeView(it); it.destroy() }; page = null }

    /** Off the main thread, then back on it unless the guide was closed. */
    private fun <T> work(what: () -> T, then: (Result<T>) -> Unit) {
        runCatching { files.execute { val r = runCatching(what); android.os.Handler(android.os.Looper.getMainLooper()).post { if (!gone) then(r) } } }
    }

    /** The buttons, where the guide has them: on a handheld with one screen. */
    fun button(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val view: View = if (list.visibility == View.VISIBLE) list else page ?: list
        fun roll(by: Int) { if (down) view.scrollBy(0, if (by < 0) -minOf(-by, view.scrollY) else by) }
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> roll(-dp(70)); KeyEvent.KEYCODE_DPAD_DOWN -> roll(dp(70))
            KeyEvent.KEYCODE_BUTTON_L1 -> roll(-view.height * 4 / 5); KeyEvent.KEYCODE_BUTTON_R1 -> roll(view.height * 4 / 5)
            KeyEvent.KEYCODE_BUTTON_X -> if (down && mode == Mode.READING && list.visibility != View.VISIBLE) contents()
            KeyEvent.KEYCODE_BUTTON_START -> if (!down && full) menu(menu.visibility != View.VISIBLE)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) {
                if (keys.visibility == View.VISIBLE) keys.visibility = View.GONE
                else if (menu.visibility == View.VISIBLE) menu(false)
                else if (mode == Mode.READING && list.visibility == View.VISIBLE) { list.visibility = View.GONE; dot(true) }
                else if (mode == Mode.FINDING && page?.canGoBack() == true) { saving = null; picks = false; page?.goBack() }
                else done()
            }
            else -> return false
        }
        return true
    }

    /** Writes the place down at once: another screen is about to open this guide. */
    fun note() { val g = reading ?: return; page?.let { runCatching { shelf.mark(g, it.place()) } } }

    fun end() {
        if (gone) return
        settle(); gone = true; saving = null
        drop(); files.shutdown()
    }

    override fun onDetachedFromWindow() { end(); super.onDetachedFromWindow() }

    private companion object { val PAPER = Color.rgb(18, 20, 28); const val PAGES = 80 }
}

/** FITA's own small keyboard. */
private class Keys(context: Context) : LinearLayout(context) {
    private val line = Glass.text(context, 17f).apply { maxLines = 1 }
    private var typed = ""
    private var hint = ""
    private var done: (String) -> Unit = {}

    init {
        orientation = VERTICAL
        val dp = { v: Int -> Glass.dp(context, v) }
        setBackgroundColor(Color.rgb(24, 26, 36)); setPadding(dp(6), dp(8), dp(6), dp(10))
        isClickable = true
        addView(line, LayoutParams(-1, -2).apply { setMargins(dp(8), dp(4), dp(8), dp(10)) })
        fun strip(vararg all: Triple<String, Float, () -> Unit>) = addView(LinearLayout(context).apply {
            for ((name, wide, act) in all) addView(Glass.text(context, 16f).apply {
                text = name; gravity = Gravity.CENTER; background = Glass.pill(context, true); setOnClickListener { act() }
            }, LayoutParams(0, dp(42), wide).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        })
        for (r in listOf("1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm-.&")) strip(*r.map { c -> Triple(c.toString(), 1f) { type(typed + c) } }.toTypedArray())
        strip(Triple("Close", 2f) { visibility = GONE }, Triple("Space", 4f) { type("$typed ") }, Triple("⌫", 2f) { type(typed.dropLast(1)) },
            Triple("Search", 2f) { if (typed.isNotBlank()) { visibility = GONE; done(typed.trim()) } })
    }

    private fun type(s: String) {
        typed = s.take(80)
        line.text = if (typed.isEmpty()) hint else "$typed▏"
        line.setTextColor(if (typed.isEmpty()) Glass.MUTED else Glass.INK)
    }

    fun ask(hint: String, start: String = "", done: (String) -> Unit) { this.hint = hint; this.done = done; type(start); visibility = View.VISIBLE }
}

/** The guide over the shelf, on a handheld with one screen. */
class GuideDialog(activity: Activity, game: Game, then: () -> Unit = {}) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val view = GuideView(activity, game) { dismiss() }
    init { setContentView(view, ViewGroup.LayoutParams(-1, -1)); setOnDismissListener { view.end(); then() } }
    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean) = view.button(e)
}
