package app.mussi.fita

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as W
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The guide over the game itself, for a handheld with one screen: a small
 * Cappy at the edge opens it, and the game is where it was when it closes.
 * She can be moved, and put away for this time by dropping her on the ✕.
 */
@SuppressLint("StaticFieldLeak") // Only ever the application's own context.
object GuideButton {
    private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
    fun wanted(c: Context) = prefs(c).getBoolean("guide button", false)
    fun want(c: Context, on: Boolean) = prefs(c).edit().putBoolean("guide button", on).apply()
    fun allowed(c: Context) = Settings.canDrawOverlays(c)

    private var context: Context? = null
    private var game: Game? = null
    private var small: View? = null
    private var away: View? = null
    private var guide: GuideView? = null
    private var over: View? = null
    private val windows get() = context!!.getSystemService(WindowManager::class.java)
    private val dp = { v: Int -> Glass.dp(context!!, v) }

    /** Home was pressed: the game is no longer there. */
    private val home = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.getStringExtra("reason").let { it == "homekey" || it == "recentapps" }) hide() } }

    /** A game was started. */
    fun show(c: Context, g: Game) {
        hide()
        if (!wanted(c) || !allowed(c)) return
        context = ContextThemeWrapper(c.applicationContext, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen); game = g
        runCatching { button() }.onFailure { hide(); return }
        @Suppress("DEPRECATION") val f = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        if (Build.VERSION.SDK_INT >= 33) c.applicationContext.registerReceiver(home, f, Context.RECEIVER_EXPORTED) else @SuppressLint("UnspecifiedRegisterReceiverFlag") c.applicationContext.registerReceiver(home, f)
    }

    /** Back at the shelf. */
    fun hide() {
        val c = context ?: return
        close()
        for (v in listOf(small, away)) v?.let { runCatching { windows.removeView(it) } }
        small = null; away = null; game = null
        runCatching { c.applicationContext.unregisterReceiver(home) }
        context = null
    }

    private fun window(wide: Int, tall: Int, flags: Int) = W(wide, tall, if (Build.VERSION.SDK_INT >= 26) W.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") W.TYPE_PHONE,
        flags or W.FLAG_LAYOUT_IN_SCREEN or W.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = W.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    @Suppress("DEPRECATION") private fun room() = Point().also { windows.defaultDisplay.getRealSize(it) }

    @SuppressLint("ClickableViewAccessibility")
    private fun button() {
        val c = context!!; val size = dp(46); val p = prefs(c)
        val at = window(size, size, W.FLAG_NOT_FOCUSABLE or W.FLAG_NOT_TOUCH_MODAL)
        fun place() { val r = room(); at.x = (p.getFloat("guide button x", 1f) * (r.x - size)).toInt(); at.y = (p.getFloat("guide button y", .30f) * (r.y - size)).toInt() }
        place()
        val v = object : FrameLayout(c) {
            // The game can turn the screen after she is there.
            override fun onConfigurationChanged(n: android.content.res.Configuration) { super.onConfigurationChanged(n); place(); if (isAttachedToWindow) windows.updateViewLayout(this, at) }
        }.apply {
            background = Glass.panel(c, 23)
            addView(ImageView(c).apply { setImageResource(R.drawable.capy_thinking); setPadding(dp(5), dp(5), dp(5), dp(5)) }, FrameLayout.LayoutParams(-1, -1))
        }
        // Nearly out of sight while nobody needs her.
        fun rest(after: Long) = v.animate().alpha(.35f).setStartDelay(after).setDuration(500).start()
        var fx = 0f; var fy = 0f; var sx = 0; var sy = 0; var moving = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.animate().cancel(); v.alpha = 1f; fx = e.rawX; fy = e.rawY; sx = at.x; sy = at.y; moving = false }
                MotionEvent.ACTION_MOVE -> {
                    if (!moving && hypot(e.rawX - fx, e.rawY - fy) > dp(10)) { moving = true; cross(true) }
                    if (moving) {
                        val r = room(); at.x = (sx + e.rawX - fx).toInt().coerceIn(0, r.x - size); at.y = (sy + e.rawY - fy).toInt().coerceIn(0, r.y - size)
                        windows.updateViewLayout(v, at); away?.alpha = if (dropped(at, size)) 1f else .7f
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moving) open()
                    else if (dropped(at, size)) { v.post { hide() } }
                    else {
                        // To the nearer side, out of the game's way.
                        val r = room(); at.x = if (at.x + size / 2 > r.x / 2) r.x - size else 0; windows.updateViewLayout(v, at)
                        p.edit().putFloat("guide button x", if (at.x == 0) 0f else 1f).putFloat("guide button y", at.y / (r.y - size).toFloat()).apply()
                    }
                    cross(false); rest(1500)
                }
                MotionEvent.ACTION_CANCEL -> { cross(false); rest(1500) }
            }
            true
        }
        windows.addView(v, at); small = v; rest(4000)
    }

    /** Where to drop her to be rid of her. */
    private fun cross(on: Boolean) {
        if (!on) { away?.let { runCatching { windows.removeView(it) } }; away = null; return }
        if (away != null) return
        val c = context ?: return; val size = dp(60); val r = room()
        val v = Glass.text(c, 22f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.panel(c, 30); alpha = .7f }
        windows.addView(v, window(size, size, W.FLAG_NOT_FOCUSABLE or W.FLAG_NOT_TOUCHABLE).apply { x = (r.x - size) / 2; y = r.y - size - dp(18) }); away = v
    }
    private fun dropped(at: W, size: Int): Boolean { val r = room(); return abs(at.x + size / 2 - r.x / 2) < dp(56) && at.y + size / 2 > r.y - dp(104) }

    /** The guide has the buttons while it is open. */
    private fun open() {
        val c = context ?: return; val g = game ?: return
        if (over != null) return
        val view = GuideView(c, g) { over?.post { close() } }
        val all = object : FrameLayout(c) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean = view.button(e) || super.dispatchKeyEvent(e)
        }.apply { addView(view, FrameLayout.LayoutParams(-1, -1)); isFocusableInTouchMode = true; @Suppress("DEPRECATION") run { systemUiVisibility = 5894 } }
        runCatching { windows.addView(all, window(W.MATCH_PARENT, W.MATCH_PARENT, W.FLAG_KEEP_SCREEN_ON)) }.onSuccess { all.requestFocus(); guide = view; over = all; small?.visibility = View.GONE }.onFailure { view.end() }
    }
    private fun close() {
        guide?.end(); guide = null
        over?.let { runCatching { windows.removeView(it) } }; over = null
        small?.visibility = View.VISIBLE
    }
}
