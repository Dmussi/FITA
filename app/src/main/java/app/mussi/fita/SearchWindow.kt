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
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { if (row >= 0) row = Glass.step(row, -1, found.size, first) else if (key >= WIDE) key -= WIDE }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { if (row >= 0) row = Glass.step(row, 1, found.size, first) else key = minOf(last, key + WIDE) }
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
