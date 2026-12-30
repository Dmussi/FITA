package app.mussi.fita

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** FITA's look for everything that isn't 3D: smoked glass over the shelf. */
object Glass {
    val INK = Color.rgb(244, 244, 248)
    val MUTED = Color.argb(190, 220, 222, 232)
    /** The colour of what matters. The player chooses it. */
    var MINT = Color.rgb(139, 233, 180)

    fun dp(context: Context, v: Int) = (v * context.resources.displayMetrics.density).toInt()

    fun panel(context: Context, radius: Int = 24) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Color.argb(214, 48, 50, 62), Color.argb(224, 24, 25, 33))).apply {
        cornerRadius = dp(context, radius).toFloat()
        setStroke(maxOf(1, dp(context, 1)), Color.argb(64, 255, 255, 255))
    }

    fun pill(context: Context, lit: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(context, 14).toFloat()
        setColor(if (lit) Color.argb(54, 255, 255, 255) else Color.TRANSPARENT)
        if (lit) setStroke(maxOf(1, dp(context, 1)), Color.argb(120, 255, 255, 255))
    }

    /** The row [by] from [at]. A press goes round from the end to the other; a held one stops there. */
    fun step(at: Int, by: Int, rows: Int, round: Boolean) = if (rows < 1) 0 else if (round) Math.floorMod(at + by, rows) else (at + by).coerceIn(0, rows - 1)

    fun text(context: Context, size: Float, colour: Int = INK, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        setTextColor(colour)
        typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = false
        // Android's own mark for the focus is a grey square behind round buttons.
        defaultFocusHighlightEnabled = false
    }

    /** Without Android's bars, as the shelf is. */
    fun bare(window: android.view.Window) {
        // Up to the edges beside a camera hole too.
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        if (android.os.Build.VERSION.SDK_INT >= 30) window.insetsController?.apply {
            hide(android.view.WindowInsets.Type.systemBars())
            systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else @Suppress("DEPRECATION") run { window.decorView.systemUiVisibility = 5894 }
    }
}

/** One of FITA's windows: no bars of Android's around it, and only its own presses. */
abstract class GlassDialog(activity: Activity, theme: Int = android.R.style.Theme_DeviceDefault_NoActionBar) : Dialog(activity, theme) {
    private val held = Held()

    /** A press or a release that is this window's. False: Android may have it. */
    protected abstract fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e)
        if (held.not(e)) return true
        val down = e.action == KeyEvent.ACTION_DOWN
        return pressed(e, down, down && e.repeatCount == 0) || super.dispatchKeyEvent(e)
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) window?.let(Glass::bare)
    }

    override fun onStart() { super.onStart(); all -= this; all += this }
    override fun onStop() { all -= this; super.onStop() }

    companion object {
        private val all = ArrayList<GlassDialog>()
        /** The window in front of the shelf, if one is open: buttons pressed on another screen are for it. */
        val top: GlassDialog? get() = all.lastOrNull { it.isShowing }
    }
}

/** Which presses belong to a window: not one that began before it opened. */
class Held {
    private val down = HashSet<Int>()
    /** True: leave this one alone. */
    fun not(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) down += e.keyCode
        else if (e.keyCode !in down) return true
        else if (e.action == KeyEvent.ACTION_UP) down -= e.keyCode
        return false
    }
}

/** One menu: a title and rows. B closes it. */
class GlassMenu(private val activity: Activity, title: String, note: String? = null, face: Int = R.drawable.capy_happy) : GlassDialog(activity) {
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity)
    private val dp = { v: Int -> Glass.dp(activity, v) }
    /** The lit row. The menu keeps it itself: after a touch Android gives
     *  focus to no row at all, and lit the whole list instead. */
    private var lit = 0
    val at get() = lit

    init {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.panel(activity)
            setPadding(dp(18), dp(20), dp(18), dp(14))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(12), dp(if (note == null) 12 else 8))
                addView(ImageView(activity).apply { setImageResource(face) }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) })
                addView(Glass.text(activity, 20f, bold = true).apply { text = title })
            })
            if (note != null) addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = note; setPadding(dp(12), 0, dp(12), dp(12)); setLineSpacing(0f, 1.15f) })
            addView(scroll.apply { isVerticalFadingEdgeEnabled = true; overScrollMode = View.OVER_SCROLL_NEVER; isFocusable = false; addView(rows) },
                // As tall as its rows, until the screen ends.
                LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(column)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.45f)
            setGravity(Gravity.CENTER)
            val wide = activity.resources.displayMetrics.widthPixels
            setLayout(minOf(dp(460), wide * 9 / 10), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    fun row(name: String, value: String? = null, picture: Int = 0, thumb: android.graphics.Bitmap? = null, act: () -> Unit): GlassMenu {
        val line = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isFocusable = false; isClickable = true
            background = Glass.pill(activity, false)
            if (picture != 0) addView(ImageView(activity).apply { setImageResource(picture); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(8).toFloat()) }
            }, LinearLayout.LayoutParams(dp(80), dp(48)).apply { rightMargin = dp(12) })
            if (thumb != null) addView(ImageView(activity).apply { setImageBitmap(thumb) }, LinearLayout.LayoutParams(dp(36), dp(27)).apply { rightMargin = dp(12) })
            addView(Glass.text(activity, 16f).apply { text = name }, LinearLayout.LayoutParams(0, -2, 1f))
            if (value != null) addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = value; maxLines = 1; maxWidth = dp(210); ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
            setOnClickListener { dismiss(); act() }
        }
        rows.addView(line, LinearLayout.LayoutParams(-1, -2))
        return this
    }

    fun open(at: Int = 0) { show(); light(at) }

    private fun light(at: Int) {
        if (rows.childCount == 0) return
        lit = at.coerceIn(0, rows.childCount - 1)
        for (i in 0 until rows.childCount) rows.getChildAt(i).background = Glass.pill(activity, i == lit)
        val row = rows.getChildAt(lit)
        scroll.post { scroll.smoothScrollTo(0, row.top - (scroll.height - row.height) / 2) }
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down && rows.childCount > 0) light(Glass.step(lit, -1, rows.childCount, first))
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down && rows.childCount > 0) light(Glass.step(lit, 1, rows.childCount, first))
            KeyEvent.KEYCODE_BUTTON_L1 -> if (down) light(lit - 8)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) light(lit + 8)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) rows.getChildAt(lit)?.performClick()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
