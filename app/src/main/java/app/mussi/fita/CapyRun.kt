package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import app.mussi.fita.core.Capy

/** The capybara running on the spot: FITA is busy. */
class CapyRun(context: Context) : View(context) {
    private var strip: Bitmap? = null
    private val from = Rect()
    private val to = Rect()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Only the row of the picture with the run on it. */
    @Suppress("DEPRECATION")
    private fun load() = runCatching {
        val all = context.assets.open("capy.webp").use { BitmapRegionDecoder.newInstance(it, false) }!!
        val cell = all.width / Capy.COLUMNS
        all.decodeRegion(Rect(0, cell * ROW, all.width, cell * (ROW + 1)), null).also { all.recycle() }
    }.getOrNull()

    override fun onDraw(canvas: Canvas) {
        val s = strip ?: load()?.also { strip = it } ?: return
        val i = (SystemClock.uptimeMillis() / 68 % Capy.COLUMNS).toInt()
        from.set(i * s.height, 0, (i + 1) * s.height, s.height)
        to.set(0, 0, width, height)
        canvas.drawBitmap(s, from, to, paint)
        if (isShown) postInvalidateOnAnimation()
    }

    private companion object { const val ROW = 2 }
}
