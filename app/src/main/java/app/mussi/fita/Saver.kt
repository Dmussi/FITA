package app.mussi.fita

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** The whole library passes by, a game at a time, over the whole screen. */
class Saver(private val activity: Activity, library: List<Game>, private val shown: (Game) -> Unit, private val go: (Game) -> Unit) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val games = library.filter(::has).shuffled()
    private val stage = FrameLayout(activity)
    /** Hears when it is over. */
    var closed: (() -> Unit)? = null
    private var at = -1
    private var now: Game? = null
    @Volatile private var over = false

    private class Seen(val game: Game, val back: Bitmap, val sharp: Boolean, val box: Bitmap?)

    init {
        window?.apply { setBackgroundDrawable(ColorDrawable(Color.BLACK)); addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        setContentView(stage.apply { setBackgroundColor(Color.BLACK) }, ViewGroup.LayoutParams(-1, -1))
        setOnDismissListener { over = true; closed?.invoke() }
        // After half an hour with nobody there Android may turn the screen off.
        stage.postDelayed({ window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }, 30 * 60_000L)
        next()
    }

    private fun next() {
        if (over || games.isEmpty()) return
        kotlin.concurrent.thread(isDaemon = true, name = "fita-saver") {
            // A picture that can't be read is passed by.
            var seen: Seen? = null; var tries = 0
            while (seen == null && !over && tries++ < 20) { at = (at + 1) % games.size; seen = runCatching { see(games[at]) }.getOrNull() }
            activity.runOnUiThread { if (!over && !activity.isDestroyed) { seen?.let(::put); stage.postDelayed(::next, if (seen == null) 30_000L else TIME) } }
        }
    }

    private fun see(g: Game): Seen? {
        val wide = activity.resources.displayMetrics.widthPixels.coerceIn(640, 1600)
        val box = Art.load(activity, g.art["covers"], 900)
        BACKS.firstNotNullOfOrNull { Art.load(activity, g.art[it], wide) }?.let { return Seen(g, it, true, box) }
        // No picture of the game itself: the box, far out of focus.
        return box?.let { Seen(g, Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(it, 12, 12, true), 96, 96, true), false, it) }
    }

    private fun put(s: Seen) {
        val old = (0 until stage.childCount).map(stage::getChildAt)
        // From side to side, so nothing burns into the screen.
        val left = at % 2 == 0; val side = if (left) Gravity.START else Gravity.END
        val back = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(s.back) }
        val page = FrameLayout(activity).apply {
            alpha = 0f
            addView(back, FrameLayout.LayoutParams(-1, -1))
            addView(android.view.View(activity).apply { background = GradientDrawable(if (left) GradientDrawable.Orientation.LEFT_RIGHT else GradientDrawable.Orientation.RIGHT_LEFT, intArrayOf(Color.argb(225, 0, 0, 0), Color.argb(if (s.sharp) 40 else 110, 0, 0, 0))) }, FrameLayout.LayoutParams(-1, -1))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = side
                val m = activity.resources.displayMetrics; val tall = m.heightPixels * 58 / 100; val room = m.widthPixels * 42 / 100
                if (s.box != null) addView(ImageView(activity).apply { setImageBitmap(s.box); scaleType = ImageView.ScaleType.FIT_CENTER; elevation = dp(12).toFloat() },
                    minOf(room.toFloat() / s.box.width, tall.toFloat() / s.box.height).let { k -> LinearLayout.LayoutParams((s.box.width * k).toInt(), (s.box.height * k).toInt()).apply { bottomMargin = dp(18) } })
                addView(Glass.text(activity, 26f, bold = true).apply { text = s.game.title; gravity = side; maxLines = 2; maxWidth = m.widthPixels * 60 / 100; ellipsize = android.text.TextUtils.TruncateAt.END; setShadowLayer(dp(6).toFloat(), 0f, dp(1).toFloat(), Color.BLACK) }, LinearLayout.LayoutParams(-2, -2))
                addView(Glass.text(activity, 15f, Glass.MUTED).apply { text = listOf(s.game.system.name, s.game.facts).filter { it.isNotBlank() }.joinToString("  ·  "); gravity = side; maxLines = 2; maxWidth = m.widthPixels * 60 / 100; setPadding(0, dp(7), 0, 0); setShadowLayer(dp(5).toFloat(), 0f, dp(1).toFloat(), Color.BLACK) }, LinearLayout.LayoutParams(-2, -2))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or side).apply { setMargins(dp(44), 0, dp(44), 0) })
        }
        stage.addView(page, FrameLayout.LayoutParams(-1, -1))
        back.animate().scaleX(1.09f).scaleY(1.09f).setInterpolator(LinearInterpolator()).setDuration(TIME + 2500).start()
        page.animate().alpha(1f).setDuration(1100).withEndAction { old.forEach(stage::removeView) }.start()
        now = s.game; shown(s.game)
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        if (!down) return true
        val g = now; dismiss()
        if (g != null && (e.keyCode == KeyEvent.KEYCODE_BUTTON_A || e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER)) go(g)
        return true
    }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_UP) dismiss(); return true }

    companion object {
        private const val TIME = 9000L
        private val BACKS = listOf("fanart", "screenshots", "titlescreens")
        private fun has(g: Game) = g.art["covers"] != null || BACKS.any { it in g.art }
        /** Whether there is anything to see. */
        fun any(library: List<Game>) = library.any(::has)

        // ---- When it comes by itself -------------------------------------------
        private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
        /** After so many minutes with nothing pressed; 0: only when it is asked for. */
        fun after(c: Context) = prefs(c).getInt("saver", 0)
        fun after(c: Context, minutes: Int) = prefs(c).edit().putInt("saver", minutes).apply()
        val TIMES = listOf(0, 1, 2, 5, 10, 20)
        fun say(minutes: Int) = if (minutes == 0) "Off" else if (minutes == 1) "After 1 Minute" else "After $minutes Minutes"
    }
}
