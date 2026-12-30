package app.mussi.fita

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as W
import app.mussi.fita.core.PixelType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cappy with her board, stamped over whatever is on the screen: a game, an
 * app, the shelf. On it are the player's name and today's date. A finger
 * moves her, two make her larger or smaller, and on the ✕ she is gone.
 */
@SuppressLint("StaticFieldLeak") // Only ever the application's own context.
object NameBoard {
    private fun prefs(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE)
    fun name(c: Context): String? = prefs(c).getString("board name", null)
    fun name(c: Context, to: String) = prefs(c).edit().putString("board name", to.trim().take(28)).apply()
    fun ready(c: Context) = name(c) != null && Settings.canDrawOverlays(c)

    private var context: Context? = null
    private var board: View? = null
    private var away: View? = null
    val up get() = board != null
    private val windows get() = context!!.getSystemService(WindowManager::class.java)
    private val dp = { v: Int -> Glass.dp(context!!, v) }
    @Suppress("DEPRECATION") private fun room() = Point().also { windows.defaultDisplay.getRealSize(it) }

    /** Main thread. False when Android or the player hasn't said yes yet. */
    fun stamp(c: Context): Boolean {
        hide()
        if (!ready(c)) return false
        context = c.applicationContext
        return runCatching { print(name(c)!!) }.onFailure { android.util.Log.w("FITA", "Board", it); hide() }.isSuccess
    }

    fun hide() {
        if (context != null) for (v in listOf(board, away)) v?.let { runCatching { windows.removeView(it) } }
        board = null; away = null; context = null
    }

    private fun window(wide: Int, tall: Int, flags: Int) = W(wide, tall, if (Build.VERSION.SDK_INT >= 26) W.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") W.TYPE_PHONE,
        flags or W.FLAG_NOT_FOCUSABLE or W.FLAG_LAYOUT_IN_SCREEN or W.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = W.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun print(name: String) {
        val c = context!!; val p = prefs(c); val v = BoardView(c, name)
        var tall = 0
        val at = window(0, 0, W.FLAG_NOT_TOUCH_MODAL)
        /** Her middle stays on the screen. */
        fun put(x: Float, y: Float) { val now = room(); at.x = (x.coerceIn(0f, now.x.toFloat()) - at.width / 2f).roundToInt(); at.y = (y.coerceIn(0f, now.y.toFloat()) - at.height / 2f).roundToInt() }
        fun place() {
            val r = room(); tall = (min(r.x / BoardView.SHAPE, r.y.toFloat()) * p.getFloat("board size", .62f)).roundToInt()
            at.height = tall; at.width = (tall * BoardView.SHAPE).roundToInt(); put(r.x * p.getFloat("board x", .5f), r.y * p.getFloat("board y", .5f))
        }
        place()
        // The next app can turn the screen: she goes to the same place on it.
        v.turned = { place(); if (v.isAttachedToWindow) windows.updateViewLayout(v, at) }
        // From the last touch to this one. A finger more or less starts anew.
        var x = 0f; var y = 0f; var span = 0f; var fingers = 0; var midX = 0f; var midY = 0f; var moved = false
        v.setOnTouchListener { _, e ->
            val up = e.actionMasked == MotionEvent.ACTION_POINTER_UP; val left = (0 until e.pointerCount).filter { !up || it != e.actionIndex }.take(2)
            // Where the fingers are on the screen: the window itself moves under them.
            val ox = e.rawX - e.getX(0); val oy = e.rawY - e.getY(0)
            val nx = ox + left.map(e::getX).average().toFloat(); val ny = oy + left.map(e::getY).average().toFloat()
            val ns = if (left.size == 2) hypot(e.getX(left[0]) - e.getX(left[1]), e.getY(left[0]) - e.getY(left[1])) else 0f
            /** All the way since the last touch, also when a slow device tells of it late. */
            fun follow() {
                if (left.size != fingers) return
                if (!moved && (fingers == 2 || hypot(nx - x, ny - y) > dp(6))) { moved = true; cross(true) }
                if (!moved) return
                val now = room(); midX += nx - x; midY += ny - y
                if (fingers == 2 && span > 0f && ns > 0f) { tall = (tall * ns / span).roundToInt().coerceIn(dp(90), (now.y * 1.3f).toInt()); at.height = tall; at.width = (tall * BoardView.SHAPE).roundToInt() }
                x = nx; y = ny; span = ns; put(midX, midY); windows.updateViewLayout(v, at); away?.alpha = if (dropped(nx, ny)) 1f else .7f
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { midX = at.x + at.width / 2f; midY = at.y + at.height / 2f; moved = false; fingers = 1; x = nx; y = ny }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> { fingers = left.size; x = nx; y = ny; span = ns }
                MotionEvent.ACTION_MOVE -> follow()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (e.actionMasked == MotionEvent.ACTION_UP) follow()
                    cross(false); val now = room()
                    if (e.actionMasked == MotionEvent.ACTION_UP && moved && dropped(nx, ny)) v.post { hide() }
                    else if (moved) p.edit().putFloat("board x", (at.x + at.width / 2f) / now.x).putFloat("board y", (at.y + at.height / 2f) / now.y).putFloat("board size", tall / min(now.x / BoardView.SHAPE, now.y.toFloat())).apply()
                }
            }
            true
        }
        windows.addView(v, at); board = v; v.press()
    }

    /** Where to drop her to be rid of her. */
    private fun cross(on: Boolean) {
        if (!on) { away?.let { runCatching { windows.removeView(it) } }; away = null; return }
        if (away != null) return
        val size = dp(60); val r = room()
        val v = Glass.text(context!!, 22f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.panel(context, 30); alpha = .7f }
        windows.addView(v, window(size, size, W.FLAG_NOT_TOUCHABLE).apply { x = (r.x - size) / 2; y = r.y - size - dp(18) }); away = v
    }
    private fun dropped(x: Float, y: Float): Boolean { val r = room(); return abs(x - r.x / 2) < dp(56) && y > r.y - dp(96) }
}

/** Cappy and what she wrote. */
private class BoardView(context: Context, private val name: String) : View(context) {
    private val capy = Decor.dress(context, BitmapFactory.decodeResource(resources, R.drawable.capy_sign, BitmapFactory.Options().apply { inScaled = false })!!)
    private val date = LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    private val fine = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Squares stay squares. */
    private val hard = Paint().apply { isFilterBitmap = false }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(64, 20, 4); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private fun squares(s: String): Bitmap? = PixelType.write(s)?.let { rows ->
        Bitmap.createBitmap(rows[0].size, rows.size, Bitmap.Config.ARGB_8888).also { b -> for (r in rows.indices) for (i in rows[r].indices) if (rows[r][i]) b.setPixel(i, r, ink.color) }
    }
    private val lines = listOf(name to squares(name), date to squares(date))

    var turned: () -> Unit = {}
    override fun onConfigurationChanged(to: android.content.res.Configuration) { super.onConfigurationChanged(to); turned() }

    /** She comes down like a stamp. */
    fun press() { alpha = 0f; scaleX = MORE; scaleY = MORE; animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170).setInterpolator(android.view.animation.AccelerateInterpolator(1.6f)).start() }

    /** As large as fits, its middle at [y]. Names in other writings get Android's own letters. */
    private fun line(c: Canvas, at: Int, x: Float, y: Float, wide: Float, tall: Float) {
        val (s, b) = lines[at]
        if (b == null) {
            ink.textSize = tall * 1.3f; val w = ink.measureText(s); if (w > wide) ink.textSize *= wide / w
            c.drawText(s, x, y - (ink.ascent() + ink.descent()) / 2, ink); return
        }
        val one = min(wide / b.width, tall / PixelType.LETTER); val left = x - b.width * one / 2; val top = y - (PixelType.ABOVE + PixelType.LETTER / 2f) * one
        c.drawBitmap(b, null, RectF(left, top, left + b.width * one, top + b.height * one), hard)
    }

    override fun onDraw(c: Canvas) {
        // A little room around her for coming down.
        val k = height / MORE / capy.height; val x = (width - capy.width * k) / 2; val y = (height - capy.height * k) / 2
        c.drawBitmap(capy, null, RectF(x, y, x + capy.width * k, y + capy.height * k), fine)
        // On the paper of her board, in the picture's own pixels. Her hands are beside the name.
        line(c, 0, x + 510f * k, y + 708f * k, 640f * k, 132f * k); line(c, 1, x + 510f * k, y + 878f * k, 722f * k, 62f * k)
    }

    companion object { private const val MORE = 1.1f; const val SHAPE = 1020f / 1292f }
}

/** The same from Android's own quick settings, so she can come in the middle of a game. */
class BoardTile : TileService() {
    override fun onStartListening() = tell()
    private fun tell() { qsTile?.apply { state = if (NameBoard.up) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() } }
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (NameBoard.up) NameBoard.hide()
        else if (!NameBoard.stamp(this)) {
            // No name yet, or Android hasn't been asked: FITA does both.
            val go = Intent(this, MainActivity::class.java).putExtra("show", "board").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 5, go, PendingIntent.FLAG_IMMUTABLE)) else @Suppress("DEPRECATION") startActivityAndCollapse(go)
        }
        tell()
    }
}
