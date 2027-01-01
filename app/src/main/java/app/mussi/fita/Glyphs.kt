package app.mussi.fita

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Quick Settings' little pictures, drawn in one colour. */
enum class Glyph { WIFI, WIFI_OFF, BLUETOOTH, QUIET, GEAR, BELL, BATTERY, SUN_LOW, SUN_HIGH, SOUND_LOW, SOUND_HIGH, SCREENS, MOON, SPEED, FAN, EQUALIZER, LINES, FAST, SLOW, PAUSE, PLAY, MUTED, SHUTTER, ROWS, AGAIN, SAVE, LOAD, LEAVE, FPS, DISC, BOOK }

object Glyphs {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** [glyph] in [colour] in the square at ([x], [y]) of side [s]; [level]
     *  0..1 for the battery. */
    fun draw(canvas: Canvas, glyph: Glyph, x: Float, y: Float, s: Float, colour: Int, level: Float = 1f) {
        fun X(f: Float) = x + f * s
        fun Y(f: Float) = y + f * s
        pen.color = colour
        pen.strokeWidth = s * 0.085f
        pen.style = Paint.Style.STROKE
        when (glyph) {
            Glyph.WIFI, Glyph.WIFI_OFF -> {
                for (r in listOf(0.18f, 0.36f, 0.54f)) {
                    canvas.drawArc(RectF(X(0.5f - r), Y(0.78f - r), X(0.5f + r), Y(0.78f + r)), 225f, 90f, false, pen)
                }
                pen.style = Paint.Style.FILL
                canvas.drawCircle(X(0.5f), Y(0.78f), s * 0.06f, pen)
                if (glyph == Glyph.WIFI_OFF) {
                    pen.style = Paint.Style.STROKE
                    canvas.drawLine(X(0.18f), Y(0.18f), X(0.82f), Y(0.86f), pen)
                }
            }
            Glyph.BLUETOOTH -> canvas.drawPath(Path().apply {
                moveTo(X(0.3f), Y(0.32f)); lineTo(X(0.68f), Y(0.66f)); lineTo(X(0.5f), Y(0.84f))
                lineTo(X(0.5f), Y(0.16f)); lineTo(X(0.68f), Y(0.34f)); lineTo(X(0.3f), Y(0.68f))
            }, pen)
            Glyph.QUIET -> {
                canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.32f, pen)
                canvas.drawLine(X(0.36f), Y(0.5f), X(0.64f), Y(0.5f), pen)
            }
            Glyph.SCREENS -> {
                val r = s * 0.06f
                canvas.drawRoundRect(RectF(X(0.16f), Y(0.12f), X(0.84f), Y(0.48f)), r, r, pen)
                canvas.drawRoundRect(RectF(X(0.24f), Y(0.58f), X(0.76f), Y(0.88f)), r, r, pen)
            }
            Glyph.MOON -> {
                pen.style = Paint.Style.FILL
                canvas.drawPath(Path().apply {
                    addCircle(X(0.48f), Y(0.52f), s * 0.34f, Path.Direction.CW)
                    op(Path().apply { addCircle(X(0.64f), Y(0.4f), s * 0.3f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                }, pen)
            }
            Glyph.SPEED -> {
                canvas.drawArc(RectF(X(0.14f), Y(0.2f), X(0.86f), Y(0.92f)), 160f, 220f, false, pen)
                canvas.drawLine(X(0.5f), Y(0.58f), X(0.68f), Y(0.38f), pen)
                pen.style = Paint.Style.FILL
                canvas.drawCircle(X(0.5f), Y(0.58f), s * 0.07f, pen)
            }
            Glyph.FAN -> {
                for (i in 0 until 3) {
                    canvas.save(); canvas.rotate(i * 120f, X(0.5f), Y(0.5f))
                    canvas.drawPath(Path().apply { moveTo(X(0.5f), Y(0.42f)); cubicTo(X(0.36f), Y(0.3f), X(0.4f), Y(0.1f), X(0.56f), Y(0.12f)); cubicTo(X(0.72f), Y(0.14f), X(0.68f), Y(0.36f), X(0.5f), Y(0.42f)); close() }, pen)
                    canvas.restore()
                }
                pen.style = Paint.Style.FILL
                canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.07f, pen)
            }
            Glyph.EQUALIZER -> for ((n, at) in listOf(0.62f, 0.32f, 0.54f).withIndex()) {
                val across = 0.24f + n * 0.26f
                pen.style = Paint.Style.STROKE
                canvas.drawLine(X(across), Y(0.16f), X(across), Y(0.84f), pen)
                pen.style = Paint.Style.FILL
                canvas.drawCircle(X(across), Y(at), s * 0.1f, pen)
            }
            Glyph.LINES -> {
                canvas.drawRoundRect(RectF(X(0.12f), Y(0.18f), X(0.88f), Y(0.82f)), s * 0.08f, s * 0.08f, pen)
                pen.strokeWidth = s * 0.05f
                for (n in 1..3) canvas.drawLine(X(0.24f), Y(0.18f + n * 0.16f), X(0.76f), Y(0.18f + n * 0.16f), pen)
            }
            Glyph.FAST -> for (n in 0..1) canvas.drawPath(Path().apply { moveTo(X(0.26f + n * 0.26f), Y(0.26f)); lineTo(X(0.48f + n * 0.26f), Y(0.5f)); lineTo(X(0.26f + n * 0.26f), Y(0.74f)) }, pen)
            Glyph.SLOW -> {
                canvas.drawCircle(X(0.5f), Y(0.56f), s * 0.3f, pen)
                canvas.drawLine(X(0.5f), Y(0.56f), X(0.5f), Y(0.38f), pen); canvas.drawLine(X(0.4f), Y(0.12f), X(0.6f), Y(0.12f), pen)
            }
            Glyph.PAUSE -> { pen.strokeWidth = s * 0.12f; canvas.drawLine(X(0.37f), Y(0.28f), X(0.37f), Y(0.72f), pen); canvas.drawLine(X(0.63f), Y(0.28f), X(0.63f), Y(0.72f), pen) }
            Glyph.PLAY -> { pen.style = Paint.Style.FILL_AND_STROKE; canvas.drawPath(Path().apply { moveTo(X(0.36f), Y(0.28f)); lineTo(X(0.72f), Y(0.5f)); lineTo(X(0.36f), Y(0.72f)); close() }, pen) }
            Glyph.MUTED -> {
                pen.style = Paint.Style.FILL
                canvas.drawPath(Path().apply { moveTo(X(0.12f), Y(0.4f)); lineTo(X(0.28f), Y(0.4f)); lineTo(X(0.48f), Y(0.22f)); lineTo(X(0.48f), Y(0.78f)); lineTo(X(0.28f), Y(0.6f)); lineTo(X(0.12f), Y(0.6f)); close() }, pen)
                pen.style = Paint.Style.STROKE
                canvas.drawLine(X(0.62f), Y(0.38f), X(0.86f), Y(0.62f), pen); canvas.drawLine(X(0.86f), Y(0.38f), X(0.62f), Y(0.62f), pen)
            }
            Glyph.SHUTTER -> {
                canvas.drawPath(Path().apply { moveTo(X(0.14f), Y(0.3f)); lineTo(X(0.32f), Y(0.3f)); lineTo(X(0.4f), Y(0.18f)); lineTo(X(0.6f), Y(0.18f)); lineTo(X(0.68f), Y(0.3f)); lineTo(X(0.86f), Y(0.3f)); lineTo(X(0.86f), Y(0.8f)); lineTo(X(0.14f), Y(0.8f)); close() }, pen)
                canvas.drawCircle(X(0.5f), Y(0.54f), s * 0.14f, pen)
            }
            Glyph.ROWS -> for (n in 0..2) canvas.drawLine(X(0.22f), Y(0.3f + n * 0.2f), X(0.78f), Y(0.3f + n * 0.2f), pen)
            Glyph.AGAIN -> {
                canvas.drawArc(RectF(X(0.2f), Y(0.2f), X(0.8f), Y(0.8f)), -40f, 290f, false, pen)
                canvas.drawPath(Path().apply { moveTo(X(0.76f), Y(0.1f)); lineTo(X(0.74f), Y(0.33f)); lineTo(X(0.52f), Y(0.3f)) }, pen)
            }
            Glyph.SAVE, Glyph.LOAD -> {
                canvas.drawPath(Path().apply { moveTo(X(0.18f), Y(0.56f)); lineTo(X(0.18f), Y(0.82f)); lineTo(X(0.82f), Y(0.82f)); lineTo(X(0.82f), Y(0.56f)) }, pen)
                canvas.drawLine(X(0.5f), Y(0.16f), X(0.5f), Y(0.6f), pen); val tip = if (glyph == Glyph.SAVE) 0.62f else 0.14f; val back = if (glyph == Glyph.SAVE) 0.44f else 0.32f
                canvas.drawPath(Path().apply { moveTo(X(0.32f), Y(back)); lineTo(X(0.5f), Y(tip)); lineTo(X(0.68f), Y(back)) }, pen)
            }
            Glyph.LEAVE -> {
                canvas.drawPath(Path().apply { moveTo(X(0.5f), Y(0.16f)); lineTo(X(0.18f), Y(0.16f)); lineTo(X(0.18f), Y(0.84f)); lineTo(X(0.5f), Y(0.84f)) }, pen)
                canvas.drawLine(X(0.42f), Y(0.5f), X(0.86f), Y(0.5f), pen); canvas.drawPath(Path().apply { moveTo(X(0.68f), Y(0.32f)); lineTo(X(0.86f), Y(0.5f)); lineTo(X(0.68f), Y(0.68f)) }, pen)
            }
            Glyph.FPS -> {
                pen.style = Paint.Style.FILL; pen.textSize = s * 0.4f; pen.textAlign = Paint.Align.CENTER; pen.isFakeBoldText = true
                canvas.drawText("FPS", X(0.5f), Y(0.64f), pen); pen.isFakeBoldText = false
            }
            Glyph.DISC -> { canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.36f, pen); canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.1f, pen) }
            Glyph.BOOK -> {
                canvas.drawRoundRect(RectF(X(0.16f), Y(0.22f), X(0.84f), Y(0.78f)), s * 0.07f, s * 0.07f, pen); canvas.drawLine(X(0.5f), Y(0.22f), X(0.5f), Y(0.78f), pen)
                for (n in 0..1) { canvas.drawLine(X(0.28f), Y(0.4f + n * 0.16f), X(0.38f), Y(0.4f + n * 0.16f), pen); canvas.drawLine(X(0.62f), Y(0.4f + n * 0.16f), X(0.72f), Y(0.4f + n * 0.16f), pen) }
            }
            Glyph.GEAR -> {
                canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.12f, pen)
                canvas.drawCircle(X(0.5f), Y(0.5f), s * 0.26f, pen)
                pen.strokeWidth = s * 0.12f
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val (c, sn) = Math.cos(a).toFloat() to Math.sin(a).toFloat()
                    canvas.drawLine(X(0.5f + c * 0.3f), Y(0.5f + sn * 0.3f), X(0.5f + c * 0.4f), Y(0.5f + sn * 0.4f), pen)
                }
            }
            Glyph.BELL -> {
                pen.style = Paint.Style.FILL
                canvas.drawPath(Path().apply {
                    moveTo(X(0.2f), Y(0.72f)); lineTo(X(0.8f), Y(0.72f)); lineTo(X(0.72f), Y(0.6f))
                    lineTo(X(0.72f), Y(0.42f))
                    arcTo(RectF(X(0.28f), Y(0.16f), X(0.72f), Y(0.64f)), 0f, -180f)
                    lineTo(X(0.28f), Y(0.6f)); close()
                }, pen)
                canvas.drawCircle(X(0.5f), Y(0.8f), s * 0.08f, pen)
            }
            Glyph.BATTERY -> {
                val r = s * 0.06f
                pen.strokeWidth = s * 0.07f
                canvas.drawRoundRect(RectF(X(0.08f), Y(0.3f), X(0.82f), Y(0.7f)), r, r, pen)
                pen.style = Paint.Style.FILL
                canvas.drawRoundRect(RectF(X(0.85f), Y(0.42f), X(0.93f), Y(0.58f)), r / 2, r / 2, pen)
                val fill = level.coerceIn(0f, 1f)
                if (fill > 0.02f) canvas.drawRoundRect(RectF(X(0.15f), Y(0.37f),
                    X(0.15f + 0.6f * fill), Y(0.63f)), r / 2, r / 2, pen)
            }
            Glyph.SUN_LOW, Glyph.SUN_HIGH -> {
                val high = glyph == Glyph.SUN_HIGH
                pen.style = Paint.Style.FILL
                canvas.drawCircle(X(0.5f), Y(0.5f), s * if (high) 0.17f else 0.13f, pen)
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = s * 0.07f
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val (c, sn) = Math.cos(a).toFloat() to Math.sin(a).toFloat()
                    val (from, to) = if (high) 0.27f to 0.42f else 0.22f to 0.3f
                    canvas.drawLine(X(0.5f + c * from), Y(0.5f + sn * from), X(0.5f + c * to), Y(0.5f + sn * to), pen)
                }
            }
            Glyph.SOUND_LOW, Glyph.SOUND_HIGH -> {
                pen.style = Paint.Style.FILL
                canvas.drawPath(Path().apply {
                    moveTo(X(0.14f), Y(0.4f)); lineTo(X(0.3f), Y(0.4f)); lineTo(X(0.5f), Y(0.22f))
                    lineTo(X(0.5f), Y(0.78f)); lineTo(X(0.3f), Y(0.6f)); lineTo(X(0.14f), Y(0.6f)); close()
                }, pen)
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = s * 0.07f
                canvas.drawArc(RectF(X(0.42f), Y(0.36f), X(0.7f), Y(0.64f)), -50f, 100f, false, pen)
                if (glyph == Glyph.SOUND_HIGH)
                    canvas.drawArc(RectF(X(0.42f), Y(0.22f), X(0.88f), Y(0.78f)), -50f, 100f, false, pen)
            }
        }
    }
}

class GlyphView(context: Context, private var glyph: Glyph, private var colour: Int = Glass.INK) : View(context) {
    private var level = 1f
    fun set(glyph: Glyph, colour: Int = this.colour, level: Float = 1f) { this.glyph = glyph; this.colour = colour; this.level = level; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        Glyphs.draw(canvas, glyph, (width - s) / 2, (height - s) / 2, s, colour, level)
    }
}
