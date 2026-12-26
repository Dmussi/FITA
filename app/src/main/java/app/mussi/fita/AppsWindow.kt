package app.mussi.fita

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import app.mussi.fita.core.StoreApp

/** Get Apps: the apps on the left, the one lit on the right, one button to have it. */
class AppsWindow(private val activity: Activity, private val at: String = ALL, private val closed: () -> Unit = {}) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private var all = Store.apps(activity)
    private var shown: List<StoreApp> = emptyList()
    private var tabs: List<String> = emptyList()
    private var tab = at
    private var lit = 0
    private var note = ""

    private val strip = LinearLayout(activity)
    private val stripScroll = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; isFocusable = false; addView(strip) }
    private val count = Glass.text(activity, 13f, Glass.MUTED)
    private val list = ListView(activity).apply {
        divider = null; selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); isFocusable = false; isVerticalScrollBarEnabled = false
        clipToPadding = false; setPadding(0, dp(4), 0, dp(20))
    }
    private val icon = ImageView(activity)
    private val name = Glass.text(activity, 23f, bold = true)
    private val by = Glass.text(activity, 13f, Glass.MUTED).apply { setPadding(0, dp(5), 0, 0) }
    private val about = Glass.text(activity, 16f).apply { setLineSpacing(0f, 1.2f); setPadding(0, dp(16), 0, 0) }
    private val state = Glass.text(activity, 14f, Glass.MUTED).apply { setLineSpacing(0f, 1.15f); setPadding(0, dp(16), 0, dp(10)) }
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Glass.MINT) }
    private val main = act("A", ::press)
    private val second = act("X", ::launch)
    private val site = act("Y", ::web)

    private val rows = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val row = old as? LinearLayout ?: LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(9), dp(14), dp(9)); minimumHeight = dp(50)
                addView(Glass.text(activity, 17f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Glass.text(activity, 13f, Glass.MINT, bold = true).apply { setPadding(dp(10), 0, 0, 0) })
            }
            val app = shown[i]
            (row.getChildAt(0) as TextView).text = app.name
            (row.getChildAt(1) as TextView).text = Store.state(app)?.takeIf { it.busy }?.let { if (it.part >= 0) "${(it.part * 100).toInt()}%" else "…" }
                ?: if (Store.behind(activity, app)) "Update" else if (Store.here(activity, app.id) != null) "✓" else ""
            row.background = Glass.pill(activity, i == lit)
            return row
        }
    }

    init {
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.rgb(14, 16, 24)))
        val head = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(activity).apply { setImageResource(R.drawable.capy_excited) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
            addView(Glass.text(activity, 22f, bold = true).apply { text = "Get Apps" })
            addView(count, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
            addView(Glass.text(activity, 16f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { dismiss() } }, LinearLayout.LayoutParams(dp(44), dp(40)))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(22), dp(20), dp(22), dp(18))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(16) })
                addView(LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(by) }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            addView(ScrollView(activity).apply { isFocusable = false; addView(about) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(state); addView(bar, LinearLayout.LayoutParams(-1, dp(6)).apply { bottomMargin = dp(12) })
            addView(LinearLayout(activity).apply { for (b in listOf(main, second, site)) addView(b, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) }) })
        }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(8))
            addView(head); addView(stripScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(10) })
            addView(LinearLayout(activity).apply { addView(list, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(18) }); addView(card, LinearLayout.LayoutParams(0, -1, 1.1f)) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(3)); text = "L1 R1  Kind     L2 R2  Skip     START  Check for Updates     SELECT  Add an App     B  Close" })
        }, ViewGroup.LayoutParams(-1, -1))
        list.adapter = rows
        list.setOnItemClickListener { _, _, i, _ -> light(i) }
        fill()
        setOnDismissListener { Store.onChange = null; closed() }
    }

    override fun show() {
        super.show()
        Store.onChange = { if (isShowing) { rows.notifyDataSetChanged(); detail() } }
        Store.refresh(activity, false) { ok -> if (ok && isShowing) { all = Store.apps(activity); fill(keep = true) } }
        Store.check(activity, all, false) { if (isShowing) fill(keep = true) }
    }

    /** Back from Android's installer: what is here may have changed. */
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) fill(keep = true) }

    private fun act(button: String, does: () -> Unit) = Glass.text(activity, 15f, bold = true).apply { gravity = Gravity.CENTER; tag = button; setOnClickListener { does() } }
    private fun TextView.shows(what: String?, strong: Boolean = false) {
        visibility = if (what == null) View.GONE else View.VISIBLE
        text = "$tag   $what"; background = Glass.pill(activity, true); setTextColor(if (strong) Glass.MINT else Glass.INK)
    }

    private fun fill(keep: Boolean = false) {
        val was = if (keep) shown.getOrNull(lit)?.key else null
        val behind = all.filter { Store.behind(activity, it) }
        // The emulators first: they are what a new handheld lacks.
        val kinds = all.flatMap { it.kinds }.distinct().sortedBy { if (it == "Emulator") "" else it }
        tabs = listOf(ALL, "Installed") + (if (behind.isEmpty()) emptyList() else listOf(UPDATES)) + kinds
        if (tab !in tabs) tab = ALL
        shown = when (tab) { ALL -> all; "Installed" -> all.filter { Store.here(activity, it.id) != null }; UPDATES -> behind; else -> all.filter { tab in it.kinds } }
        lit = shown.indexOfFirst { it.key == was }.let { if (it >= 0) it else if (keep) lit.coerceIn(0, maxOf(0, shown.size - 1)) else 0 }
        strip.removeAllViews()
        for (t in tabs) strip.addView(Glass.text(activity, 15f, if (t == tab) Glass.INK else Glass.MUTED, bold = t == tab).apply {
            text = if (t == UPDATES) "$t (${behind.size})" else if (t == "Emulator") "Emulators" else t
            background = Glass.pill(activity, t == tab); setPadding(dp(16), dp(9), dp(16), dp(9)); setOnClickListener { turn(t) }
        })
        strip.post { strip.getChildAt(tabs.indexOf(tab))?.let { stripScroll.smoothScrollTo(it.left - (stripScroll.width - it.width) / 2, 0) } }
        count.text = note.ifEmpty { "${shown.size} ${if (shown.size == 1) "app" else "apps"}" }
        rows.notifyDataSetChanged()
        if (!keep) list.setSelection(0)
        detail()
    }

    private fun turn(to: String) { tab = to; fill() }

    private fun light(to: Int) {
        if (shown.isEmpty()) return
        lit = to.coerceIn(0, shown.size - 1)
        rows.notifyDataSetChanged(); detail()
        list.setSelectionFromTop(lit, list.height / 2 - dp(25))
    }

    private fun detail() {
        val app = shown.getOrNull(lit)
        for (v in listOf<View>(icon, state, bar, main, second, site)) v.visibility = if (app == null) View.INVISIBLE else View.VISIBLE
        if (app == null) { name.text = "Nothing here"; by.text = ""; about.text = if (tab == "Installed") "None of these apps are installed yet." else ""; return }
        val here = Store.here(activity, app.id); val behind = Store.behind(activity, app); val s = Store.state(app)
        name.text = app.name
        by.text = listOf(app.author, Uri.parse(app.url).host.orEmpty().removePrefix("www.")).filter { it.isNotBlank() }.distinct().joinToString("  ·  ")
        val own = here?.applicationInfo?.let { runCatching { activity.packageManager.getApplicationIcon(it) }.getOrNull() }
        icon.setImageDrawable(own); icon.visibility = if (own == null) View.GONE else View.VISIBLE
        about.text = app.about
        val version = here?.let { "Installed: ${it.versionName}" + if (behind) "\nNew: ${Store.offer(app)?.version}" else "" } ?: "Not installed"
        state.text = if (s == null || s.says == "Installed") version else if (s.busy) s.says else "$version\n${s.says}"
        state.setTextColor(if (s?.bad == true) Color.rgb(255, 170, 150) else Glass.MUTED)
        bar.visibility = if (s?.busy == true) View.VISIBLE else View.INVISIBLE
        bar.isIndeterminate = (s?.part ?: -1f) < 0; if (!bar.isIndeterminate) bar.progress = ((s?.part ?: 0f) * 1000).toInt()
        main.shows(if (s?.busy == true) "Working…" else if (here == null) "Install" else if (behind) "Update" else "Check for Update", here == null || behind)
        second.shows(if (here != null) "Open" else if (Pack.MINE in app.kinds) "Remove" else null)
        site.shows("Website")
    }

    private fun press() { shown.getOrNull(lit)?.let { Store.get(activity, it) } }
    private fun launch() {
        val app = shown.getOrNull(lit) ?: return
        if (Store.here(activity, app.id) == null) { if (Pack.MINE in app.kinds) { Store.remove(activity, app); all = Store.apps(activity); fill(keep = true) }; return }
        activity.packageManager.getLaunchIntentForPackage(app.id)?.let { runCatching { activity.startActivity(it) } }
    }
    private fun web() { shown.getOrNull(lit)?.let { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Store.offer(it)?.page ?: it.url))) } } }

    private fun add() {
        GlassAsk(activity, "Add an App", "Its address: a GitHub or Codeberg project, an F-Droid page, or a page with a download.", "github.com/name/project") { typed ->
            if (Store.add(activity, typed)) { all = Store.apps(activity); turn(Pack.MINE) }
            else { note = "That isn't an address FITA can use."; fill(keep = true); note = "" }
        }.show()
    }

    private fun checkAll() {
        note = "Checking…"; fill(keep = true)
        Store.refresh(activity, true) { ok ->
            if (ok) all = Store.apps(activity)
            Store.check(activity, all, true) { n -> if (isShowing) { note = if (n == 0) "Everything is up to date" else ""; if (n > 0) turn(UPDATES) else fill(keep = true); note = "" } }
        }
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        fun next(by: Int) = turn(tabs[Math.floorMod(tabs.indexOf(tab) + by, tabs.size)])
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) light(Glass.step(lit, -1, shown.size, first))
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) light(Glass.step(lit, 1, shown.size, first))
            KeyEvent.KEYCODE_BUTTON_L2 -> if (down) light(lit - 8)
            KeyEvent.KEYCODE_BUTTON_R2 -> if (down) light(lit + 8)
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_DPAD_LEFT -> if (first) next(-1)
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) next(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) press()
            KeyEvent.KEYCODE_BUTTON_X -> if (first) launch()
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) web()
            KeyEvent.KEYCODE_BUTTON_START -> if (first) checkAll()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) add()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return false
        }
        return true
    }

    companion object { const val ALL = "All"; const val UPDATES = "Updates"; const val EMULATORS = "Emulator" }
}

/** One line to type, with Android's own keyboard. */
class GlassAsk(activity: Activity, title: String, note: String, hint: String, secret: Boolean = false, start: String = "", private val done: (String) -> Unit) : GlassDialog(activity) {
    private val line = EditText(activity)
    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        line.apply {
            setTextColor(Glass.INK); setHintTextColor(Glass.MUTED); this.hint = hint; textSize = 17f; isSingleLine = true
            if (start.isNotEmpty()) { setText(start); setSelection(start.length) }
            inputType = InputType.TYPE_CLASS_TEXT or (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI); imeOptions = EditorInfo.IME_ACTION_DONE
            background = Glass.pill(activity, true); setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnEditorActionListener { _, _, _ -> finish(); true }
        }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(24), dp(20), dp(24), dp(20))
            addView(Glass.text(activity, 20f, bold = true).apply { text = title })
            addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = note; setPadding(0, dp(8), 0, dp(14)); setLineSpacing(0f, 1.15f) })
            addView(line, LinearLayout.LayoutParams(-1, -2))
            addView(Glass.text(activity, 15f, Glass.MINT, bold = true).apply { text = "START   Done"; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setPadding(0, dp(12), 0, dp(12)); setOnClickListener { finish() } },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        })
        window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); setDimAmount(.5f); setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            setLayout(minOf(dp(520), activity.resources.displayMetrics.widthPixels * 9 / 10), -2)
        }
        line.requestFocus()
    }
    private fun finish() { val t = line.text.toString(); dismiss(); if (t.isNotBlank()) done(t) }
    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_START -> if (!down) finish(); KeyEvent.KEYCODE_BUTTON_B -> if (!down) dismiss(); else -> return false }
        return true
    }
}

/** A code to type on another screen, or with [scan] a link that has the code
 *  in it, also as a QR code for a phone. Closes itself once that was done. */
class CodeWindow(private val activity: Activity, address: String, code: String, scan: Boolean = false) : GlassDialog(activity) {
    @Volatile var gone = false; private set
    private val open = { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }; Unit }
    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        val square = if (scan) Qr.picture(address) else null
        // Side by side with the QR code where the screen is wide, one above the other where it is tall.
        val screen = activity.resources.displayMetrics
        val wide = screen.widthPixels > screen.heightPixels
        val side = minOf(dp(220), minOf(screen.widthPixels, screen.heightPixels) * 11 / 20, screen.widthPixels * 2 / 5)
        val room = if (square != null && wide) minOf(dp(300), screen.widthPixels * 9 / 10 - side - dp(68)) else 0
        // On a narrow screen the words beside it get smaller, so they still fit.
        val k = if (room > 0) room.toFloat() / dp(300) else 1f
        fun line(size: Float, colour: Int, what: String, above: Int) = Glass.text(activity, size * k, colour, bold = size > 18).apply { text = what; gravity = Gravity.CENTER; setPadding(0, dp(above), 0, 0); setLineSpacing(0f, 1.15f) }
        val words = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(line(15f, Glass.MUTED, if (scan) "Scan with your phone, or go to" else "On your phone or computer, go to", 0))
            addView(line(if (scan) 17f else 22f, Glass.MINT, address.removePrefix("https://").removePrefix("http://").removePrefix("www."), 8))
            addView(line(15f, Glass.MUTED, if (scan) "and check that it shows this code" else "and type this code", 18))
            addView(line(40f, Glass.INK, code, 8).apply { letterSpacing = .08f })
            addView(line(14f, Glass.MUTED, "FITA waits here until you're done.", 18))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                for ((name, act) in listOf("A   Open It Here" to open, "B   Cancel" to { dismiss() })) addView(Glass.text(activity, 15f * k).apply { text = name; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setPadding(dp((18 * k).toInt()), dp(12), dp((18 * k).toInt()), dp(12)); setOnClickListener { act() } }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(5), dp(18), dp(5), 0) })
            })
        }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Glass.panel(activity); setPadding(dp(30), dp(24), dp(30), dp(20))
            if (square != null) {
                orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                // Not smoothed: a camera wants sharp corners.
                val picture = android.graphics.drawable.BitmapDrawable(activity.resources, square).apply { isFilterBitmap = false }
                addView(ImageView(activity).apply { setImageDrawable(picture); scaleType = ImageView.ScaleType.FIT_XY; contentDescription = "QR code of the pairing link" },
                    LinearLayout.LayoutParams(side, side).apply { if (wide) rightMargin = dp(24) else bottomMargin = dp(18) })
                addView(words, LinearLayout.LayoutParams(if (wide) room else -2, -2))
            } else addView(words)
        })
        window?.apply { setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); setDimAmount(.55f); addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND or android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        setCanceledOnTouchOutside(false)
        setOnDismissListener { gone = true }
    }
    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> if (first) open(); KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss(); else -> return false }
        return true
    }
}
