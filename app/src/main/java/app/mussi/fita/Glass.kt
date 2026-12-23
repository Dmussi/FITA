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
    val MINT = Color.rgb(139, 233, 180)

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

    fun text(context: Context, size: Float, colour: Int = INK, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        setTextColor(colour)
        typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = false
    }
}

/** One menu: a title and rows. B closes it. */
class GlassMenu(private val activity: Activity, title: String, note: String? = null, face: Int = R.drawable.capy_happy) :
    Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar) {
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity)
    private val dp = { v: Int -> Glass.dp(activity, v) }
    /** The lit row. The menu keeps it itself: after a touch Android gives
     *  focus to no row at all, and lit the whole list instead. */
    private var lit = 0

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
                LinearLayout.LayoutParams(-1, 0, 1f).apply { height = ViewGroup.LayoutParams.WRAP_CONTENT; weight = 0f })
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

    fun row(name: String, value: String? = null, act: () -> Unit): GlassMenu {
        val line = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isFocusable = false; isClickable = true
            background = Glass.pill(activity, false)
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

    /** Buttons pressed while the menu is up. The one that opened it was
     *  pressed before, and letting go of it must not close the menu. */
    private val held = HashSet<Int>()

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) held += e.keyCode
        else if (e.keyCode !in held) return true
        else if (e.action == KeyEvent.ACTION_UP) held -= e.keyCode
        val down = e.action == KeyEvent.ACTION_DOWN
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) light(lit - 1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) light(lit + 1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) rows.getChildAt(lit)?.performClick()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return super.dispatchKeyEvent(e)
        }
        return true
    }
}
