package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mussi.fita.core.Slang
import kotlin.math.abs

/** What left and right move, when it is lit. */
interface Nudged { fun nudge(by: Int) }

/** A shader's settings, each a slider with a mark where it began. Fingers and buttons both move them. */
@SuppressLint("ViewConstructor")
class TuneView(context: Context, private val knobs: List<Slang.Knob>, values: Map<String, Float>, private val changed: (Slang.Knob, Float) -> Unit) : ScrollView(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private inner class Line(val knob: Slang.Knob, var now: Float) : LinearLayout(context), Nudged {
        private val value = Glass.text(context, 14f, Glass.MUTED)
        private val rail = object : View(context) {
            private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
            private var downX = 0f; private var downY = 0f; private var mine = false
            private val left get() = dp(12).toFloat(); private val right get() = width - dp(12).toFloat()
            private fun x(v: Float) = left + (right - left) * ((v - knob.low) / (knob.high - knob.low)).coerceIn(0f, 1f)
            override fun onDraw(c: Canvas) {
                val y = height / 2f; val t = dp(5) / 2f; val from = x(knob.start); val at = x(now)
                pen.color = Color.argb(60, 255, 255, 255); c.drawRoundRect(left, y - t, right, y + t, t, t, pen)
                // What is different from how the shader came.
                pen.color = Glass.MINT; c.drawRect(minOf(from, at), y - t, maxOf(from, at), y + t, pen)
                pen.color = Color.argb(150, 255, 255, 255); c.drawRect(from - dp(1), y - dp(8), from + dp(1), y + dp(8), pen)
                pen.color = if (now == knob.start) Glass.INK else Glass.MINT; c.drawCircle(at, y, dp(9).toFloat(), pen)
            }
            private fun take(px: Float) = move(knob.low + (knob.high - knob.low) * ((px - left) / (right - left)).coerceIn(0f, 1f))
            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; mine = false }
                    // Up and down goes through the list, along the rail is the slider's.
                    MotionEvent.ACTION_MOVE -> { if (!mine && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) { mine = true; parent.requestDisallowInterceptTouchEvent(true) }; if (mine) take(e.x) }
                    MotionEvent.ACTION_UP -> if (!mine) take(e.x)
                }
                return true
            }
        }
        init {
            orientation = VERTICAL; setPadding(dp(6), dp(8), dp(6), 0)
            addView(LinearLayout(context).apply {
                setPadding(dp(8), 0, dp(8), 0)
                addView(Glass.text(context, 15f).apply { text = knob.name; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LayoutParams(0, -2, 1f)); addView(value)
            })
            addView(rail, LayoutParams(-1, dp(34))); tell()
        }
        private fun tell() { value.text = knob.says(now); value.setTextColor(if (now == knob.start) Glass.MUTED else Glass.MINT); rail.invalidate() }
        fun move(to: Float) { val v = knob.near(to); if (v == now) return; now = v; tell(); changed(knob, v) }
        override fun nudge(by: Int) = move(now + by * knob.step)
        fun back() { now = knob.start; tell() }
    }

    private val lines = knobs.map { Line(it, values[it.id] ?: it.start) }
    private var lit = -1
    /** The one that is lit. */
    val knob: Slang.Knob? get() = lines.getOrNull(lit)?.knob

    init {
        isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(20)); isFocusable = false
        addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; for (l in lines) addView(l, LinearLayout.LayoutParams(-1, -2)) })
    }

    /** With buttons one slider is lit. */
    fun light(at: Int) {
        if (lines.isEmpty()) return
        lit = at.coerceIn(0, lines.size - 1)
        for ((i, l) in lines.withIndex()) l.background = if (i == lit) Glass.pill(context, true) else null
        val l = lines[lit]; post { smoothScrollTo(0, l.top - (height - l.height) / 2) }
    }
    fun step(by: Int, round: Boolean) = light(Glass.step(lit, by, lines.size, round))
    fun nudge(by: Int) { lines.getOrNull(lit)?.nudge(by) }
    /** All as the shader came. */
    fun reset() { for (l in lines) l.back() }
}

/** The same without a game beside it. What changes is seen when one starts. */
class TuneWindow(activity: Activity, title: String, knobs: List<Slang.Knob>, values: Map<String, Float>, changed: (Slang.Knob, Float) -> Unit, private val reset: () -> Unit, private val closed: () -> Unit) : GlassDialog(activity) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val view = TuneView(activity, knobs, values, changed)

    init {
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(18), dp(18), dp(18), dp(14))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), dp(6))
                addView(Glass.text(activity, 20f, bold = true).apply { text = title; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = "X  Reset"; setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { clear() } })
                addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = "B  Done"; setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { dismiss() } })
            })
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.CENTER)
            val m = activity.resources.displayMetrics; setLayout(minOf(dp(560), m.widthPixels * 9 / 10), if (knobs.size > 5) m.heightPixels * 9 / 10 else ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        setOnDismissListener { closed() }
        view.light(0)
    }
    private fun clear() { view.reset(); reset() }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) view.step(-1, first)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) view.step(1, first)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) view.nudge(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) view.nudge(1)
            KeyEvent.KEYCODE_BUTTON_L1 -> if (down) view.nudge(-5)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) view.nudge(5)
            KeyEvent.KEYCODE_BUTTON_X -> if (!down) clear()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
