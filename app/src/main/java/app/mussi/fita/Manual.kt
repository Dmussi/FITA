package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A game's own booklet, page by page. Android draws the PDF itself. */
object Manual {
    fun open(context: Context, uri: Uri): PdfRenderer = context.contentResolver.openFileDescriptor(uri, "r")!!.let { f -> try { PdfRenderer(f) } catch (e: Throwable) { f.close(); throw e } }

    /** A page [k] times its size, on paper. */
    fun page(pdf: PdfRenderer, i: Int, k: (Int, Int) -> Float): Bitmap = pdf.openPage(i).use { p ->
        val s = k(p.width, p.height).coerceAtMost(4096f / max(p.width, p.height))
        Bitmap.createBitmap(max(1, (p.width * s).toInt()), max(1, (p.height * s).toInt()), Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE); p.render(it, null, Matrix().apply { setScale(s, s) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    /** Its first page as it lies in the lid, for a page of this [shape]. */
    fun cover(context: Context, uri: Uri, shape: Float): Bitmap? = runCatching {
        val first = open(context, uri).use { pdf -> page(pdf, 0) { _, h -> 720f / h } }
        // Some are scanned with the back and the front in one picture: the front is on the right.
        val front = if (first.width > first.height * 1.25f && first.width / first.height.toFloat() > shape * 1.5f) Bitmap.createBitmap(first, first.width / 2, 0, first.width - first.width / 2, first.height) else first
        val h = 720; val w = (h * shape).toInt()
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); c.drawColor(Color.rgb(34, 34, 40))
            val near = front.width / front.height.toFloat() / shape
            // A little of its edge may go, but never much.
            val s = if (near in .8f..1.25f) max(w / front.width.toFloat(), h / front.height.toFloat()) else min(w / front.width.toFloat(), h / front.height.toFloat())
            val fw = front.width * s; val fh = front.height * s
            c.drawBitmap(front, null, RectF((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }.getOrNull()
}

/** The manual over the whole screen: two pages at a time where they fit, as an open booklet. */
class ManualWindow(private val activity: Activity, private val game: Game, private val uri: Uri) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val sheet = Sheet(activity)
    private val hint: TextView = Glass.text(activity, 13f).apply { background = Glass.panel(activity, 16); val d = { v: Int -> Glass.dp(activity, v) }; setPadding(d(14), d(7), d(14), d(7)) }
    private val hide = Runnable { hint.animate().alpha(0f).setDuration(300).start() }
    private val drawer = Executors.newSingleThreadExecutor()
    private val prefs = activity.getSharedPreferences("manuals", Context.MODE_PRIVATE)
    /** Only the drawer touches it. */
    private var pdf: PdfRenderer? = null
    private var pages = 0
    /** Page numbers seen together. */
    private var leaves: List<List<Int>> = emptyList()
    private var at = 0
    private var zoom = 0
    private var asked = 0

    init {
        setContentView(FrameLayout(activity).apply {
            setBackgroundColor(Color.rgb(16, 16, 20)); addView(sheet, FrameLayout.LayoutParams(-1, -1))
            addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Glass.dp(activity, 10) })
        }, ViewGroup.LayoutParams(-1, -1))
        hint.text = "Opening…"
        setOnDismissListener { hint.removeCallbacks(hide); leaves.getOrNull(at)?.let { prefs.edit().putInt(game.key, it.first()).apply() }; drawer.execute { runCatching { pdf?.close() }; pdf = null }; drawer.shutdown() }
        sheet.sized = { begin() }
    }

    private fun begin() {
        val wide = sheet.width / sheet.height.toFloat()
        drawer.execute {
            val size = runCatching {
                val p = pdf ?: Manual.open(activity, uri).also { pdf = it }
                // The second page tells more than the cover, which may be a spread of its own.
                p.pageCount to p.openPage(min(1, p.pageCount - 1)).use { it.width / it.height.toFloat() }
            }.getOrNull()
            activity.runOnUiThread {
                if (!isShowing) return@runOnUiThread
                if (size == null || size.first == 0) { android.widget.Toast.makeText(activity, if (uri.scheme == "file") "This manual can't be read." else "This manual can't be opened. Its card or folder may not be available right now.", android.widget.Toast.LENGTH_LONG).show(); if (uri.scheme == "file") java.io.File(uri.path!!).delete(); return@runOnUiThread dismiss() }
                val here = leaves.getOrNull(at)?.first() ?: prefs.getInt(game.key, 0)
                pages = size.first
                val two = size.second * 2 <= wide * 1.3f && pages > 2
                // The cover alone, then left and right as they were bound.
                leaves = if (two) listOf(listOf(0)) + (1 until pages).chunked(2) else (0 until pages).map { listOf(it) }
                at = leaves.indexOfFirst { here in it }.coerceAtLeast(0)
                draw()
            }
        }
    }

    private fun draw() {
        val now = leaves.getOrNull(at) ?: return; val mine = ++asked; val w = sheet.width; val h = sheet.height; val k = ZOOMS[zoom]
        hint.text = (if (now.size == 2) "${now[0] + 1}-${now[1] + 1}" else "${now[0] + 1}") + " of $pages     L1 R1  Page     A  Zoom     B  " + if (zoom > 0) "Whole Page" else "Close"
        hint.animate().cancel(); hint.alpha = 1f; hint.removeCallbacks(hide); hint.postDelayed(hide, 2600)
        drawer.execute {
            if (mine != asked) return@execute
            val p = pdf ?: return@execute
            val out = runCatching { now.map { i -> Manual.page(p, i) { pw, ph -> min(w / now.size / pw.toFloat(), h / ph.toFloat()) * k } } }.getOrNull()
            activity.runOnUiThread { if (isShowing && mine == asked && out != null) sheet.show(out) }
        }
    }

    private fun turn(by: Int) { val to = (at + by).coerceIn(0, max(0, leaves.size - 1)); if (to != at) { at = to; sheet.top(); draw(); Sounds.play(Sounds.Of.TICK) } }
    private fun zoom(to: Int) { zoom = to; sheet.grow(ZOOMS[to]); draw() }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        val step = sheet.height * .12f
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> if (down) turn(1)
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> if (down) turn(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) { if (zoom > 0) sheet.pan(-step, 0f) else turn(1) }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) { if (zoom > 0) sheet.pan(step, 0f) else turn(-1) }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) sheet.pan(0f, -step)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) sheet.pan(0f, step)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) zoom((zoom + 1) % ZOOMS.size)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (e.action == KeyEvent.ACTION_UP) { if (zoom > 0) zoom(0) else dismiss() }
            KeyEvent.KEYCODE_BUTTON_Y -> if (e.action == KeyEvent.ACTION_UP) dismiss()
            else -> return false
        }
        return true
    }

    /** One or two pages side by side, moved about when they are bigger than the screen. */
    @SuppressLint("ViewConstructor")
    private inner class Sheet(context: Context) : View(context) {
        var sized: () -> Unit = {}
        private var pictures: List<Bitmap> = emptyList()
        /** How big they are shown against how they were drawn: a zoom is there at once, and sharp a moment later. */
        private var scale = 1f
        private var drawnFor = 1f
        private var x = 0f
        private var y = 0f
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        fun show(list: List<Bitmap>) { pictures = list; drawnFor = ZOOMS[zoom]; scale = 1f; pan(0f, 0f) }
        fun grow(k: Float) { val was = drawnFor * scale; x *= k / was; y *= k / was; scale = k / drawnFor; pan(0f, 0f) }
        fun top() { x = 0f; y = Float.MAX_VALUE / 4 }
        fun pan(dx: Float, dy: Float) {
            val w = pictures.sumOf { it.width } * scale; val h = (pictures.maxOfOrNull { it.height } ?: 0) * scale
            val mx = max(0f, (w - width) / 2); val my = max(0f, (h - height) / 2)
            x = (x + dx).coerceIn(-mx, mx); y = (y + dy).coerceIn(-my, my); invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w > 0 && h > 0) post { sized() } }
        override fun onDraw(c: Canvas) {
            var left = width / 2f + x - pictures.sumOf { it.width } * scale / 2
            for (b in pictures) { val w = b.width * scale; val h = b.height * scale; val top = height / 2f + y - h / 2; c.drawBitmap(b, null, RectF(left, top, left + w, top + h), smooth); left += w }
        }

        private val touch = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean { zoom((zoom + 1) % ZOOMS.size); return true }
            override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { if (zoom > 0) pan(-dx, -dy); return true }
            override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { if (zoom == 0 && abs(vx) > abs(vy) && abs(vx) > 400) turn(if (vx < 0) 1 else -1); return true }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { if (zoom == 0) turn(if (e.x > width / 2) 1 else -1); return true }
        })
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent) = touch.onTouchEvent(e)
    }

    private companion object { val ZOOMS = floatArrayOf(1f, 1.8f, 3f) }
}
