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
    private const val FAN = 1.3f
    private fun file(s: GameSystem) = "consoles/${s.id}.webp"

    /** Width over height, without reading the whole picture. */
    fun shape(context: Context, system: GameSystem): Float = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(file(system)).use { BitmapFactory.decodeStream(it, null, size) }
        size.outWidth / size.outHeight.toFloat()
    }.getOrNull()?.takeIf { it.isFinite() && it > 0 } ?: PLATE

    fun picture(context: Context, system: GameSystem): Bitmap =
        runCatching { context.assets.open(file(system)).use { BitmapFactory.decodeStream(it) } }.getOrNull() ?: plate(system.name)

    fun shape(context: Context, place: Place): Float = place.system?.let { shape(context, it) } ?: FAN
    fun picture(context: Context, place: Place): Bitmap = place.system?.let { picture(context, it) } ?: fan(context, place)

    /** Some of its covers, one in front of the others, and the capybara who keeps them. */
    private fun fan(context: Context, place: Place): Bitmap = Bitmap.createBitmap(720, (720 / FAN).toInt(), Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val foot = b.height - 44f; val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val covers = place.games.take(3).map { g -> Art.load(context, g.art["covers"], 460) ?: plate(g.title) }
        pen.maskFilter = android.graphics.BlurMaskFilter(16f, android.graphics.BlurMaskFilter.Blur.NORMAL); pen.color = Color.argb(170, 0, 0, 0)
        c.drawOval(90f, foot - 16f, 640f, foot + 22f, pen); pen.maskFilter = null
        // The last first, so the newest is in front.
        for (i in covers.indices.reversed()) {
            val cover = covers[i]; val k = minOf(400f / cover.height, 400f / cover.width) * (if (i == 0) 1f else .92f)
            val w = cover.width * k; val h = cover.height * k; val x = 360f + floatArrayOf(-20f, 140f, -165f)[i]
            c.save(); c.rotate(floatArrayOf(-2f, 9f, -10f)[i], x, foot)
            val at = RectF(x - w / 2, foot - h, x + w / 2, foot)
            pen.color = Color.argb(120, 0, 0, 0); c.drawRoundRect(at.left - 5, at.top - 3, at.right + 5, at.bottom + 4, 12f, 12f, pen)
            pen.color = Color.WHITE; c.drawBitmap(cover, null, at, pen)
            if (i > 0) { pen.color = Color.argb(70, 0, 0, 0); c.drawRect(at, pen) }
            c.restore()
        }
        val face = BitmapFactory.decodeResource(context.resources, when (place.id) { "recent" -> R.drawable.capy_wink; "favorites" -> R.drawable.capy_happy; else -> R.drawable.capy_excited })
        pen.color = Color.WHITE; c.drawBitmap(face, null, RectF(500f, foot - 172f, 680f, foot + 8f), pen)
    }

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
