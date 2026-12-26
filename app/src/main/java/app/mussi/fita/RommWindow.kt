package app.mussi.fita

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import app.mussi.fita.core.RommNames
import app.mussi.fita.core.SaveNames
import java.util.concurrent.Executors

/** The games on the player's RomM server: a console on top, its games left, the one lit right. */
class RommWindow(private val activity: Activity, private val romm: Romm, private val library: () -> List<Game>, private val folder: () -> Uri?,
                 private val choose: () -> Unit, private val go: (Game) -> Unit) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private class Tab(val name: String, val shelf: Romm.Shelf?, val search: String) {
        val roms = ArrayList<Romm.Rom>(); var from = 0; var total = -1; var loading = false; var wrong: String? = null
        val done get() = total in 0..from
    }
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val ask = Executors.newSingleThreadExecutor()
    private val draw = Executors.newSingleThreadExecutor()
    private val pictures = LruCache<Int, Bitmap>(40)
    private var tabs: List<Tab> = emptyList()
    private var tab: Tab? = null
    private var lit = 0
    private var says = "Asking your RomM server…"
    /** What is on the shelf, as the ROM folder names it. */
    private var here: Map<String, Game> = emptyMap()

    private val strip = LinearLayout(activity)
    private val stripScroll = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; isFocusable = false; addView(strip) }
    private val count = Glass.text(activity, 13f, Glass.MUTED)
    private val list = ListView(activity).apply {
        divider = null; selector = ColorDrawable(Color.TRANSPARENT); isFocusable = false; isVerticalScrollBarEnabled = false
        clipToPadding = false; setPadding(0, dp(4), 0, dp(20))
    }
    private val cover = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val name = Glass.text(activity, 22f, bold = true).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.1f) }
    private val by = Glass.text(activity, 13f, Glass.MUTED).apply { setPadding(0, dp(8), 0, 0); setLineSpacing(0f, 1.15f) }
    private val about = Glass.text(activity, 15f).apply { setLineSpacing(0f, 1.2f); setPadding(0, dp(14), 0, 0) }
    private val aboutScroll = ScrollView(activity).apply { isFocusable = false; addView(about) }
    private val state = Glass.text(activity, 14f, Glass.MUTED).apply { setLineSpacing(0f, 1.15f); setPadding(0, dp(12), 0, dp(10)) }
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Glass.MINT) }
    private val main = Glass.text(activity, 15f, Glass.MINT, bold = true).apply { gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { press() } }

    private val rows = object : BaseAdapter() {
        override fun getCount() = tab?.roms?.size ?: 0
        override fun getItem(i: Int) = tab!!.roms[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val row = old as? LinearLayout ?: LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(9), dp(14), dp(9)); minimumHeight = dp(50)
                addView(Glass.text(activity, 17f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Glass.text(activity, 13f, Glass.MINT, bold = true).apply { setPadding(dp(10), 0, 0, 0) })
            }
            val all = tab!!.roms; val rom = all[i]
            // Two versions of a game are told apart by what their files say.
            val twin = all.getOrNull(i - 1)?.name == rom.name || all.getOrNull(i + 1)?.name == rom.name
            (row.getChildAt(0) as TextView).text = rom.name + if (twin) SaveNames.stem(rom.file).let { f -> f.indexOf('(').let { if (it < 0) "" else "  " + f.substring(it) } } else ""
            (row.getChildAt(1) as TextView).text = RommHome.state(rom)?.takeIf { it.busy }?.let { if (it.part >= 0) "${(it.part * 100).toInt()}%" else "…" }
                ?: if (shelved(rom) != null) "✓" else if (tab!!.shelf == null) rom.system.name else ""
            row.background = Glass.pill(activity, i == lit)
            return row
        }
    }

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val head = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(activity).apply { setImageResource(R.drawable.capy_happy) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
            addView(Glass.text(activity, 22f, bold = true).apply { text = "RomM Games" })
            addView(count, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
            addView(Glass.text(activity, 16f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { dismiss() } }, LinearLayout.LayoutParams(dp(44), dp(40)))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(22), dp(20), dp(22), dp(18))
            addView(LinearLayout(activity).apply {
                addView(cover, LinearLayout.LayoutParams(dp(120), dp(150)).apply { rightMargin = dp(18) })
                addView(LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(by) }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            addView(aboutScroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(state); addView(bar, LinearLayout.LayoutParams(-1, dp(6)).apply { bottomMargin = dp(12) })
            addView(main, LinearLayout.LayoutParams(-1, dp(46)))
        }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(8))
            addView(head); addView(stripScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(10) })
            addView(LinearLayout(activity).apply { addView(list, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(18) }); addView(card, LinearLayout.LayoutParams(0, -1, 1.1f)) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(3)); text = "L1 R1  System     L2 R2  Skip     Y  Search     START  Refresh     B  Close" })
        }, ViewGroup.LayoutParams(-1, -1))
        list.adapter = rows
        list.setOnItemClickListener { _, _, i, _ -> lit = i; rows.notifyDataSetChanged(); detail() }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
            override fun onScroll(v: AbsListView?, first: Int, seen: Int, all: Int) { if (all > 0 && first + seen > all - 20) more() }
        })
        setOnDismissListener { RommHome.onChange = null; ask.shutdownNow(); draw.shutdownNow() }
    }

    override fun show() {
        super.show()
        RommHome.onChange = { if (isShowing) { know(); rows.notifyDataSetChanged(); detail() } }
        know(); start()
    }

    private fun know() { here = library().associateBy { it.key.lowercase() } }
    private fun shelved(rom: Romm.Rom): Game? {
        val file = RommNames.safe(rom.file)
        if (!rom.many) return here["${rom.system.id}/$file".lowercase()]
        return here.values.firstOrNull { it.system === rom.system && "/$file/" in Uri.decode(it.id) }
    }

    private fun post(does: () -> Unit) = activity.runOnUiThread { if (isShowing) does() }

    private fun start() {
        says = "Asking your RomM server…"; tabs = emptyList(); tab = null; fill()
        ask.execute {
            val r = runCatching { romm.shelves() }
            post {
                r.onSuccess { all -> tabs = all.map { Tab(it.system.name, it, "") }; says = if (all.isEmpty()) "Your RomM server has no games FITA can show." else ""; if (tabs.isEmpty()) fill() else turn(tabs[0]) }
                    .onFailure { says = "${it.message}  START tries again."; fill() }
            }
        }
    }

    private fun more() {
        val t = tab ?: return
        if (!isShowing || t.loading || t.done || t.wrong != null) return
        t.loading = true
        ask.execute {
            val r = runCatching { romm.roms(t.shelf, t.search, t.from) }
            post {
                t.loading = false
                r.onSuccess { p -> t.from += p.seen; t.total = if (p.seen == 0) t.from else p.total; val had = t.roms.mapTo(HashSet()) { it.id }; t.roms += p.roms.filter { it.id !in had } }.onFailure { t.wrong = it.message }
                if (tab === t) { rows.notifyDataSetChanged(); detail(); counted(); if (t.roms.size < 20) more() }
            }
        }
    }

    private fun counted() {
        val t = tab
        count.text = if (t == null) "" else if (t.wrong != null) "${t.wrong}  START tries again." else if (t.total < 0) "Loading…" else if (t.search.isNotEmpty() && t.done) "${t.roms.size} found" else "${t.total} ${if (t.total == 1) "game" else "games"}"
    }

    private fun turn(to: Tab) { tab = to; lit = 0; fill(); list.setSelection(0); more() }

    private fun fill() {
        strip.removeAllViews()
        for (t in tabs) strip.addView(Glass.text(activity, 15f, if (t === tab) Glass.INK else Glass.MUTED, bold = t === tab).apply {
            text = t.name; background = Glass.pill(activity, t === tab); setPadding(dp(16), dp(9), dp(16), dp(9)); setOnClickListener { turn(t) }
        })
        strip.post { strip.getChildAt(tabs.indexOf(tab))?.let { stripScroll.smoothScrollTo(it.left - (stripScroll.width - it.width) / 2, 0) } }
        rows.notifyDataSetChanged(); counted(); detail()
    }

    private fun light(to: Int) {
        val n = tab?.roms?.size ?: 0; if (n == 0) return
        lit = to.coerceIn(0, n - 1)
        rows.notifyDataSetChanged(); detail()
        list.setSelectionFromTop(lit, list.height / 2 - dp(25))
        if (lit > n - 20) more()
    }

    @Volatile private var shown = -1
    private fun detail() {
        val rom = tab?.roms?.getOrNull(lit)
        for (v in listOf<View>(cover, state, bar, main)) v.visibility = if (rom == null) View.INVISIBLE else View.VISIBLE
        if (rom == null) {
            shown = -1; by.text = ""; about.text = ""
            name.text = says.ifEmpty { if (tab?.loading == true || (tab?.total ?: 0) < 0 && tab?.wrong == null) "Loading…" else "Nothing here" }; return
        }
        val s = RommHome.state(rom); val there = shelved(rom)
        name.text = rom.name
        by.text = listOf(rom.system.name, SaveNames.size(rom.size)).joinToString("  ·  ") + "\n" + rom.file
        if (shown != rom.id) { shown = rom.id; about.text = rom.about; aboutScroll.scrollTo(0, 0); picture(rom) }
        state.text = if (s != null && (s.busy || s.bad)) s.says else if (there != null) "On your shelf" else "Not on this device"
        state.setTextColor(if (s?.bad == true) Color.rgb(255, 170, 150) else Glass.MUTED)
        bar.visibility = if (s?.busy == true) View.VISIBLE else View.INVISIBLE
        bar.isIndeterminate = (s?.part ?: -1f) < 0; if (!bar.isIndeterminate) bar.progress = ((s?.part ?: 0f) * 1000).toInt()
        main.text = "A   " + if (s?.busy == true) "Stop" else if (there != null) "Show It on the Shelf" else if (s?.bad == true) "Try Again" else "Download"
    }

    private fun picture(rom: Romm.Rom) {
        val ready = pictures[rom.id]; cover.setImageBitmap(ready)
        if (ready != null || rom.cover.isBlank()) return
        draw.execute {
            // Gone by while scrolling: not worth asking for.
            if (shown != rom.id) return@execute
            val b = runCatching {
                val raw = romm.picture(rom.cover); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
                o.inSampleSize = 1; while (o.outHeight / (o.inSampleSize * 2) >= 420) o.inSampleSize *= 2
                o.inJustDecodeBounds = false; BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
            }.getOrNull() ?: return@execute
            post { pictures.put(rom.id, b); if (shown == rom.id) cover.setImageBitmap(b) }
        }
    }

    private fun press() {
        val rom = tab?.roms?.getOrNull(lit) ?: return
        if (RommHome.state(rom)?.busy == true) { RommHome.stop(rom); return }
        shelved(rom)?.let { dismiss(); go(it); return }
        val to = folder()
        if (to != null && Library.writable(activity, to)) { RommHome.get(activity, to, rom); return }
        GlassMenu(activity, "Where do games go?", if (to == null) "Choose your ROM folder. FITA puts each game in its system's folder there." else "FITA may only read your ROM folder. Choose it once more, so it can put games in it too.", R.drawable.capy_thinking)
            .row("Choose the ROM Folder") { dismiss(); choose() }.row("Not Now") {}.open()
    }

    private fun search() {
        if (tabs.isEmpty()) return
        GlassAsk(activity, "Search RomM", "In every system.", "A game's name") { typed ->
            val t = Tab("“${typed.trim()}”", null, typed.trim())
            tabs = listOf(t) + tabs.filter { it.shelf != null }; turn(t)
        }.show()
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        // Round the end only once the whole list is here: before that, its end isn't the end.
        fun step(by: Int) { val t = tab ?: return; light(Glass.step(lit, by, t.roms.size, first && t.done)) }
        fun next(by: Int) { if (tabs.isNotEmpty()) turn(tabs[Math.floorMod(tabs.indexOf(tab) + by, tabs.size)]) }
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) step(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) step(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (down) light(lit - 8)
            KeyEvent.KEYCODE_BUTTON_R2 -> if (down) light(lit + 8)
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_DPAD_LEFT -> if (first) next(-1)
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) next(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) press()
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) search()
            KeyEvent.KEYCODE_BUTTON_START -> if (first) start()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
