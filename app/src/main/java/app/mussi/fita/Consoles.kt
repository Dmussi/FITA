package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import app.mussi.fita.core.GameSystem

/** The consoles' pictures. One with none gets a plate with its name. */
object Consoles {
    private const val PLATE = 1.6f
    private fun file(s: GameSystem) = "consoles/${s.id}.webp"

    /** Width over height, without reading the whole picture. */
    fun shape(context: Context, system: GameSystem): Float = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(file(system)).use { BitmapFactory.decodeStream(it, null, size) }
        size.outWidth / size.outHeight.toFloat()
    }.getOrNull()?.takeIf { it.isFinite() && it > 0 } ?: PLATE

    fun picture(context: Context, system: GameSystem): Bitmap =
        runCatching { context.assets.open(file(system)).use { BitmapFactory.decodeStream(it) } }.getOrNull() ?: plate(system.name)

    private fun plate(name: String): Bitmap {
        val w = 480
        val h = (w / PLATE).toInt()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            val box = RectF(6f, 6f, w - 6f, h - 6f)
            c.drawRoundRect(box, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.rgb(74, 78, 92), Color.rgb(30, 32, 40), Shader.TileMode.CLAMP) })
            c.drawRoundRect(box, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.argb(90, 255, 255, 255) })
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 68f; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
            while (p.measureText(name) > w * .84f) p.textSize -= 2f
            c.drawText(name, w / 2f, h / 2f - (p.ascent() + p.descent()) / 2f, p)
        }
    }
}
