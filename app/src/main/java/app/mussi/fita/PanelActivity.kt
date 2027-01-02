package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import kotlin.math.abs

/**
 * The second screen's game page for a device with one screen, over the game at
 * its side. Start and Select open it in FITA's own player, which holds the game
 * meanwhile. All of it can be reached with buttons.
 */
class PanelActivity : Activity() {
    private val dp = { v: Int -> Glass.dp(this, v) }
    private val held = Held()
    private lateinit var page: GamePage
    private lateinit var side: FrameLayout
    /** What A presses, and where it was: a page that changes keeps the place. */
    private var lit: View? = null
    private var x = 0; private var y = 0
    private var buttons = true
    private var down: View? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Commands.target = Player.PORT
        page = GamePage(this, leave = ::finish, guide = { game?.let { GuideDialog(this, it).show() } })
        side = FrameLayout(this).apply { background = Glass.panel(this@PanelActivity, 20); setPadding(dp(14), dp(12), dp(14), dp(12)); isClickable = true; addView(page, FrameLayout.LayoutParams(-1, -1)) }
        page.wide = { all ->
            lit?.foreground = null; lit = null
            side.background = if (all) android.graphics.drawable.ColorDrawable(Color.rgb(20, 21, 30)) else Glass.panel(this, 20)
            side.layoutParams = if (all) FrameLayout.LayoutParams(-1, -1) else beside()
        }
        setContentView(FrameLayout(this).apply {
            addView(side, beside())
            // Beside it is the game.
            setOnClickListener { finish() }
        })
        Glass.bare(window)
        // With nothing focused, Android keeps the first press after a touch to itself.
        side.isFocusableInTouchMode = true; side.defaultFocusHighlightEnabled = false; side.requestFocus()
        side.viewTreeObserver.addOnGlobalLayoutListener { if (buttons && page.chooser == null && lit?.let { it.isAttachedToWindow && it.isShown } != true) again()?.let(::light) }
        val g = game
        if (g != null) page.show(g)
        // FITA was closed behind the game.
        else kotlin.concurrent.thread(isDaemon = true) { val id = prefs(this).getString("panel game", null); val found = Library.kept(applicationContext).firstOrNull { it.id == id }; runOnUiThread { if (!isDestroyed) { if (found == null) finish() else { game = found; page.show(found) } } } }
    }
    private fun beside(): FrameLayout.LayoutParams { val w = resources.displayMetrics.widthPixels; return FrameLayout.LayoutParams(maxOf(dp(350), w * 46 / 100).coerceAtMost(w * 94 / 100), -1, Gravity.END).apply { setMargins(0, dp(8), dp(8), dp(8)) } }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) Glass.bare(window) }
    /** Away from the game: coming back, it goes on. */
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }

    // ---- Buttons -------------------------------------------------------------------

    private fun place(v: View): Rect { val p = IntArray(2); v.getLocationInWindow(p); return Rect(p[0], p[1], p[0] + v.width, p[1] + v.height) }
    private fun middle(v: View) = place(v).let { it.centerX() to it.centerY() }
    private fun all(v: View, to: ArrayList<View> = ArrayList()): List<View> {
        if (v.visibility != View.VISIBLE || v.width == 0) return to
        if (v is Nudged || v !== side && v.isClickable) to += v else if (v is ViewGroup) for (i in 0 until v.childCount) all(v.getChildAt(i), to)
        return to
    }
    private fun seen(v: View) = v.getGlobalVisibleRect(Rect())
    private fun near() = all(side).filter(::seen).minByOrNull { v -> middle(v).let { (a, b) -> abs(a - x) + 2 * abs(b - y) } }
    /** The list something lies in. What is out of sight there can only be reached from inside. */
    private fun within(v: View): View? { var p = v.parent; while (p is View && p !== side) { if (p is ScrollView || p is HorizontalScrollView) return p; p = p.parent }; return null }

    /** Where it was on each page, for the way back. */
    private val places = arrayOfNulls<Pair<Int, Int>>(3)
    private fun again(): View? {
        if (x == 0 && page.first.width > 0) return page.first
        places[page.deep]?.let { (a, b) -> x = a; y = b }
        for (n in page.deep + 1..2) places[n] = null
        return near()
    }
    private fun light(v: View) {
        lit?.foreground = null; lit = v
        v.foreground = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.argb(36, 255, 255, 255)); setStroke(dp(2), Glass.MINT) }
        v.requestRectangleOnScreen(Rect(0, -dp(24), v.width, v.height + dp(24)), true)
        val deep = page.deep; v.post { if (v.isAttachedToWindow) middle(v).let { (a, b) -> x = a; y = b; places[deep] = a to b } }
    }
    private fun go(dx: Int, dy: Int) {
        val from = lit?.takeIf { it.isAttachedToWindow && it.isShown } ?: return near()?.let(::light) ?: Unit
        val a = place(from); val home = within(from)
        fun next(some: List<View>) = some.filter { it !== from }.mapNotNull { v ->
            val b = place(v)
            val far = if (dy != 0) (b.centerY() - a.centerY()) * dy else (b.centerX() - a.centerX()) * dx
            val clear = if (dy != 0) if (dy > 0) b.top >= a.centerY() else b.bottom <= a.centerY() else if (dx > 0) b.left >= a.centerX() else b.right <= a.centerX()
            // To the side only within the same row.
            val aside = if (dy != 0) abs(b.centerX() - a.centerX()) else abs(b.centerY() - a.centerY())
            if (!clear || far <= 0 || dx != 0 && aside > maxOf(a.height(), b.height()) / 2) null else v to far * 3 + aside
        }.minByOrNull { it.second }?.first
        val there = all(side)
        (next(there.filter { within(it) === home }) ?: next(there.filter { within(it) !== home && seen(it) }))?.let(::light)
    }
    /** As a finger would: what has to be held is held. */
    private fun touch(v: View, action: Int) { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, action, v.width / 2f, v.height / 2f, 0).let { v.dispatchTouchEvent(it); it.recycle() } }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean { if (buttons) { buttons = false; lit?.foreground = null; lit = null }; return super.dispatchTouchEvent(e) }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e)
        if (held.not(e)) return true
        val press = e.action == KeyEvent.ACTION_DOWN; buttons = true
        // The looks have a button for everything.
        page.chooser?.let { if (e.keyCode in LOOKS) { it.key(e); return true } }
        val slider = lit as? Nudged
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (press) go(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (press) go(0, 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (press) slider?.nudge(-1) ?: go(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (press) slider?.nudge(1) ?: go(1, 0)
            KeyEvent.KEYCODE_BUTTON_L1 -> if (press) slider?.nudge(-5)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (press) slider?.nudge(5)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (press) { if (e.repeatCount == 0 && slider == null) lit?.let { down = it; touch(it, MotionEvent.ACTION_DOWN) } } else { down?.let { touch(it, MotionEvent.ACTION_UP) }; down = null }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!press && !page.back()) finish()
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT -> if (!press) finish()
            else -> return super.dispatchKeyEvent(e)
        }
        return true
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        page.chooser?.let { if (e.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) && e.actionMasked == MotionEvent.ACTION_MOVE) it.trigger(maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)), maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))) }
        return super.dispatchGenericMotionEvent(e)
    }

    companion object {
        private val LOOKS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT)
        private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
        fun wanted(c: Context) = prefs(c).getBoolean("panel", true)
        fun want(c: Context, on: Boolean) = prefs(c).edit().putBoolean("panel", on).apply()
        private var game: Game? = null
        /** The game that starts now. */
        fun about(c: Context, g: Game) { game = g; prefs(c).edit().putString("panel game", g.id).apply() }
    }
}
