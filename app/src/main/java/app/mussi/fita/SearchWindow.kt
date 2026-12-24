package app.mussi.fita

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.mussi.fita.core.Played
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Finds a game in every system. Letters on the left, for the buttons or a finger. */
class SearchWindow(private val activity: Activity, private val library: List<Game>, private val open: (Game) -> Unit) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val keys = ArrayList<TextView>()
    private val line = Glass.text(activity, 24f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START }
    private val says = Glass.text(activity, 13f, Glass.MUTED).apply { setPadding(0, dp(8), 0, dp(8)) }
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(rows) }
    private var typed = ""
    private var found: List<Game> = emptyList()
    private var key = 0
    /** The row lit on the right, or -1 while the letters have the buttons. */
    private var row = -1

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        val grid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            for (r in letters.chunked(WIDE)) addView(LinearLayout(activity).apply {
                for (c in r) addView(Glass.text(activity, 20f, bold = true).apply {
                    text = c.toString(); gravity = Gravity.CENTER; val i = keys.size; keys += this
                    setOnClickListener { key = i; row = -1; type(typed + c) }
                }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            })
            addView(LinearLayout(activity).apply {
                for ((name, act) in listOf<Pair<String, () -> Unit>>("Y  Space" to { type("$typed ") }, "X  Delete" to { type(typed.dropLast(1)) })) addView(Glass.text(activity, 15f).apply {
                    text = name; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { act() }
                }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(3), dp(8), dp(3), 0) })
            })
        }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(8))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(ImageView(activity).apply { setImageResource(R.drawable.capy_thinking) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
                addView(line, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Glass.text(activity, 16f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { dismiss() } }, LinearLayout.LayoutParams(dp(44), dp(40)))
            })
            addView(LinearLayout(activity).apply {
                addView(ScrollView(activity).apply { isFocusable = false; addView(grid) }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(22) })
                addView(LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(says); addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)) }, LinearLayout.LayoutParams(0, -1, 1.2f))
            }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(3)); text = "A  Choose     Y  Space     X  Delete     R1  Results     B  Close" })
        }, ViewGroup.LayoutParams(-1, -1))
        type("")
    }

    private fun type(to: String) {
        typed = to.trimStart().take(40)
        line.text = if (typed.isEmpty()) "Search" else "$typed▏"; line.setTextColor(if (typed.isEmpty()) Glass.MUTED else Glass.INK)
        found = Played.find(typed, library) { it.title }.take(40)
        says.text = if (typed.isBlank()) "${library.size} games to look in" else if (found.isEmpty()) "No game with that name" else if (found.size == 40) "The first 40" else "${found.size} found"
        rows.removeAllViews()
        for (g in found) rows.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(11), dp(14), dp(11))
            addView(Glass.text(activity, 17f).apply { text = g.title; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = g.system.name; setPadding(dp(10), 0, 0, 0) })
            defaultFocusHighlightEnabled = false; setOnClickListener { choose(g) }
        })
        row = -1; scroll.scrollTo(0, 0); paint()
    }

    private fun choose(g: Game) { dismiss(); open(g) }

    private fun paint() {
        for ((i, k) in keys.withIndex()) k.background = Glass.pill(activity, row < 0 && i == key)
        for (i in 0 until rows.childCount) rows.getChildAt(i).background = Glass.pill(activity, i == row)
        rows.getChildAt(row)?.let { v -> scroll.post { scroll.smoothScrollTo(0, v.top - (scroll.height - v.height) / 2) } }
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        val last = keys.size - 1
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { if (row >= 0) row = maxOf(0, row - 1) else if (key >= WIDE) key -= WIDE }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { if (row >= 0) row = minOf(found.size - 1, row + 1) else key = minOf(last, key + WIDE) }
            // Off the letters' edge are the results, and back.
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) { if (row >= 0) row = -1 else if (key % WIDE > 0) key-- }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down && row < 0) { if (key % WIDE < WIDE - 1 && key < last) key++ else if (first && found.isNotEmpty()) row = 0 }
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first && found.isNotEmpty()) row = 0
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first) row = -1
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) { if (row >= 0) found.getOrNull(row)?.let(::choose) else type(typed + letters[key]); return true }
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DEL -> if (down) type(typed.dropLast(1))
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_SPACE -> if (first) type("$typed ")
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (!down) dismiss(); return true }
            else -> { val c = e.unicodeChar.toChar(); if (first && c.isLetterOrDigit()) type(typed + c.uppercaseChar()) else return false; return true }
        }
        if (down) paint()
        return true
    }

    private companion object { const val WIDE = 6 }
}

/** What was played, and how much. */
class PlayWindow(private val activity: Activity, library: List<Game>, private val plays: Plays) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val scroll = ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false }

    /** The last seven days. */
    private inner class Week : View(activity) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        override fun onDraw(c: Canvas) {
            val days = (6 downTo 0).map { plays.today() - it }; val most = maxOf(3600L, days.maxOf(plays::day))
            val one = width / 7f; val foot = dp(26).toFloat(); val head = dp(24).toFloat(); val room = height - foot - head
            for ((i, d) in days.withIndex()) {
                val x = one * (i + .5f); val s = plays.day(d); val h = maxOf(dp(3).toFloat(), room * s / most)
                pen.color = if (s == 0L) Color.argb(50, 255, 255, 255) else if (d == plays.today()) Glass.MINT else Color.argb(150, 139, 233, 180)
                c.drawRoundRect(x - one * .28f, head + room - h, x + one * .28f, head + room, dp(6).toFloat(), dp(6).toFloat(), pen)
                pen.color = Glass.MUTED; pen.textSize = dp(12).toFloat()
                c.drawText(LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), x, height - dp(6).toFloat(), pen)
                // Short, and never wider than its day.
                val t = Played.time(s).replace(" min", "m").replace(" h", "h"); if (t.isNotEmpty()) { pen.measureText(t).let { if (it > one * .96f) pen.textSize *= one * .96f / it }; pen.color = Glass.INK; c.drawText(t, x, head + room - h - dp(6), pen) }
            }
        }
    }

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        val top = library.mapNotNull { g -> plays.of(g)?.let { g to it } }.filter { it.second.seconds >= 60 }.sortedByDescending { it.second.seconds }.take(20)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        for ((i, p) in top.withIndex()) rows.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(9), dp(4), dp(9))
            addView(Glass.text(activity, 15f, Glass.MUTED).apply { text = "${i + 1}" }, LinearLayout.LayoutParams(dp(34), -2))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Glass.text(activity, 16f, bold = true).apply { text = p.first.title; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = "${p.first.system.name}  ·  ${p.second.times} ${if (p.second.times == 1) "time" else "times"}"; setPadding(0, dp(3), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Glass.text(activity, 15f, Glass.MINT, bold = true).apply { text = Played.time(p.second.seconds) })
        })
        if (top.isEmpty()) rows.addView(Glass.text(activity, 15f, Glass.MUTED).apply { text = "Play something from FITA and it shows up here."; setLineSpacing(0f, 1.2f) })
        scroll.addView(rows)
        fun card(name: String, inside: View) = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(20), dp(18), dp(20), dp(14))
            addView(Glass.text(activity, 17f, bold = true).apply { text = name; setPadding(0, 0, 0, dp(10)) }); addView(inside, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val week = (0..6).sumOf { plays.day(plays.today() - it) }
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(8))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(ImageView(activity).apply { setImageResource(R.drawable.capy_happy) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
                addView(Glass.text(activity, 22f, bold = true).apply { text = "Play Time" })
                addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = "${Played.time(plays.total()).ifEmpty { "Nothing yet" }} in all" }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
                addView(Glass.text(activity, 16f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.pill(activity, true); setOnClickListener { dismiss() } }, LinearLayout.LayoutParams(dp(44), dp(40)))
            })
            addView(LinearLayout(activity).apply {
                addView(card("This week" + Played.time(week).let { if (it.isEmpty()) "" else "  ·  $it" }, Week()), LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(16) })
                addView(card("Most played", scroll), LinearLayout.LayoutParams(0, -1, 1f))
            }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(14) })
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(3)); text = "Only games started from FITA count. It stays on this device.     B  Close" })
        }, ViewGroup.LayoutParams(-1, -1))
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) scroll.smoothScrollBy(0, -dp(110))
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) scroll.smoothScrollBy(0, dp(110))
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_A -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
