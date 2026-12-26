package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.mussi.fita.core.CartFace
import app.mussi.fita.core.LabelBox
import app.mussi.fita.core.LabelCrop
import app.mussi.fita.core.Picture
import app.mussi.fita.core.Skins
import app.mussi.fita.core.SwitchFiles
import kotlin.math.max
import kotlin.math.min

/** What is seen of a shut box: ready first, so no box stands bare. What no scan has, FITA prints itself. */
class BoxArt(val front: Bitmap, val pictures: Map<Picture, Bitmap>, val glow: Bitmap, val aspect: Float?, internal val w: Float, internal val h: Float, internal val mean: Int)
/** What is seen once it opens, and what the screen shows. [play] is that one's shape. */
class InnerArt(val pictures: Map<Picture, Bitmap>, val play: Float)

object Art {
    /** A cover's longer side: smaller on a device with little memory. */
    @Volatile var edge = 720
    private val bold: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    fun load(context: Context, uri: Uri?, edge: Int = this.edge): Bitmap? = uri?.let {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, it)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val big = max(info.size.width, info.size.height)
                if (big > edge) d.setTargetSize(max(1, info.size.width * edge / big), max(1, info.size.height * edge / big))
            }
        }.getOrNull()
    }

    fun box(context: Context, game: Game, boxOf: (Float?) -> Pair<Float, Float>, depth: Float): BoxArt {
        val scan = load(context, game.art["covers"])
        val aspect = scan?.let { it.width / it.height.toFloat() }
        val (w, h) = boxOf(aspect)
        val tall = edge
        val front = scan ?: printed(game, (tall * w / max(w, h)).toInt(), (tall * h / max(w, h)).toInt())
        val glow = Bitmap.createScaledBitmap(front, 16, 16, true).let { soften(it) }
        val mean = average(glow)
        return BoxArt(front, mapOf(
            Picture.FRONT to (if (SwitchFiles.native(game.file)) sealed(context, front) else front),
            Picture.SPINE to (load(context, game.art["spines"])?.let(::upright) ?: spine(game, front, depth / h)),
            Picture.TOP to top(game, w / depth, mean)), glow, aspect, w, h, mean)
    }

    /** The golden N in a corner of the cover: this one runs natively. */
    private fun sealed(context: Context, front: Bitmap): Bitmap = canvas(front.width, front.height) { c ->
        c.drawBitmap(front, 0f, 0f, null)
        val o = BitmapFactory.Options().apply { inScaled = false }
        val seal = BitmapFactory.decodeResource(context.resources, R.drawable.native_seal, o) ?: return@canvas
        val d = c.width * .27f; val m = c.width * .035f
        c.drawBitmap(seal, null, RectF(c.width - m - d, c.height - m - d, c.width - m, c.height - m), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }

    fun inner(context: Context, game: Game, box: BoxArt, label: Pair<Float, Float>, round: Boolean): InnerArt {
        val front = box.front; val shape = box.w / box.h
        val shot = load(context, game.art["screenshots"] ?: game.art["titlescreens"], 480)
        val cart = cartridge(context, game, round)
        val title = (load(context, game.art["titlescreens"]) ?: load(context, game.art["screenshots"]))?.let(::crisp)?.let { if (game.system.id == "gb") green(it) else it }
        // A DS or 3DS shows both its screens in one picture, one over the other.
        val twin = title != null && game.system.id in setOf("nds", "3ds") && title.height > title.width * 1.05f
        val play = if (twin) Bitmap.createBitmap(title!!, 0, 0, title.width, title.height / 2) else title ?: if (game.system.id == "gb") green(front) else front
        val low = if (twin) Bitmap.createBitmap(title!!, 0, title.height - title.height / 2, title.width, title.height / 2) else null
        return InnerArt(mapOf(
            Picture.BACK to (load(context, game.art["backcovers"]) ?: back(game, shape, box.mean, shot)),
            Picture.INSIDE to (game.art["manuals"]?.let { Manual.cover(context, it, shape) } ?: booklet(game, shape, shot ?: front)),
            Picture.PLAY to play,
            Picture.LABEL to (cart?.second ?: label(context, game, front, label.first / label.second, round))) +
            (cart?.let { mapOf(Picture.SHELL to it.first) } ?: emptyMap()) + (low?.let { mapOf(Picture.PLAY_LOW to it) } ?: emptyMap()),
            if (title == null) shape else CartFace.onTelevision(play.width / play.height.toFloat()))
    }

    /** As the first Game Boy showed it: its light and dark in that screen's greens. */
    private fun green(b: Bitmap): Bitmap = canvas(b.width, b.height) { c ->
        val dark = floatArrayOf(24f, 58f, 30f); val light = floatArrayOf(164f, 186f, 34f); val grey = floatArrayOf(.299f, .587f, .114f)
        val m = FloatArray(20); for (r in 0..2) { for (k in 0..2) m[r * 5 + k] = grey[k] * (light[r] - dark[r]) / 255f; m[r * 5 + 4] = dark[r] }; m[18] = 1f
        c.drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(m) })
    }

    /** An old game's small picture made bigger with its pixels whole, so it isn't a blur on a big screen. */
    private fun crisp(b: Bitmap): Bitmap = if (max(b.width, b.height) > 420) b else Bitmap.createScaledBitmap(b, b.width * 3, b.height * 3, false)

    private fun scan(context: Context, game: Game) = load(context, game.art["physicalmedia"], 900)?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }

    /**
     * The front of the cartridge as its scan shows it, over FITA's own where
     * the scan is clear, and the sticker cut from that. Null when there is no
     * scan of all of it.
     */
    private fun cartridge(context: Context, game: Game, round: Boolean): Pair<Bitmap, Bitmap>? {
        val skin = Skins[game.system.id] ?: return null
        if (round || game.system.id == "psp") return null
        val scan = scan(context, game) ?: return null
        val px = IntArray(scan.width * scan.height).also { scan.getPixels(it, 0, scan.width, 0, 0, scan.width, scan.height) }
        val at = CartFace.whole(px, scan.width, scan.height, skin.aspect) ?: return null
        val own = runCatching { context.assets.open("carts/${game.system.id}.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull() ?: return null
        val face = canvas(own.width, own.height) { c ->
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            c.drawBitmap(own, 0f, 0f, p)
            c.drawBitmap(scan, Rect(at[0], at[1], at[2], at[3]), Rect(0, 0, c.width, c.height), p)
        }
        val s = CartFace.sticker(skin)
        val x = (s[0] * face.width).toInt().coerceIn(0, face.width - 2); val y = (s[1] * face.height).toInt().coerceIn(0, face.height - 2)
        return face to Bitmap.createBitmap(face, x, y, ((s[2] - s[0]) * face.width).toInt().coerceIn(1, face.width - x), ((s[3] - s[1]) * face.height).toInt().coerceIn(1, face.height - y))
    }

    /**
     * The sticker on the cartridge. ES-DE's physicalmedia is a scan of the
     * whole cartridge or card, so the sticker is found on it and cut out. With
     * no scan, the cover stands in.
     */
    private fun label(context: Context, game: Game, front: Bitmap, shape: Float, round: Boolean): Bitmap {
        val scan = scan(context, game)
        if (scan != null && (round || game.system.id == "psp")) return trimmed(scan)
        if (scan != null) {
            val px = IntArray(scan.width * scan.height).also { scan.getPixels(it, 0, scan.width, 0, 0, scan.width, scan.height) }
            val box = (if (game.system.id == "switch") LabelCrop.sticker(px, scan.width, scan.height)?.let { intArrayOf(it[0], it[1], it[0] + it[2], it[1] + it[3]) } else null)
                ?: LabelBox.find(px, scan.width, scan.height)
            if (box != null) return Bitmap.createBitmap(scan, box[0], box[1], box[2] - box[0], box[3] - box[1])
            // Shaped like the sticker already: it is one.
            if (scan.width / scan.height.toFloat() / shape in .8f..1.25f) return scan
        }
        // A thin strip has no room for a cover: the title goes there.
        if (shape > 3.4f) return canvas(768, (768 / shape).toInt()) { c ->
            c.drawColor(tone(average(front), .8f))
            val p = text(c.height * .56f).apply { textAlign = Paint.Align.CENTER }
            while (p.measureText(game.title) > c.width * .92f && p.textSize > 12f) p.textSize -= 1f
            c.drawText(game.title, c.width / 2f, c.height / 2f - (p.ascent() + p.descent()) / 2f, p)
        }
        return cut(front, shape, 512)
    }

    /** Without the clear margin round it, so a disc's scan fills the disc. */
    private fun trimmed(b: Bitmap): Bitmap {
        var l = b.width; var t = b.height; var r = -1; var d = -1
        for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) if (Color.alpha(b.getPixel(x, y)) > 100) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y
        }
        if (r - l < b.width / 4 || d - t < b.height / 4) return b
        return Bitmap.createBitmap(b, l, t, r - l + 1, d - t + 1)
    }

    private fun canvas(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap =
        Bitmap.createBitmap(max(2, w), max(2, h), Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun average(b: Bitmap): Int {
        val p = Bitmap.createScaledBitmap(b, 1, 1, true)
        return p.getPixel(0, 0)
    }

    private fun soften(b: Bitmap): Bitmap = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 5, 5, true), 32, 32, true)

    private fun tone(c: Int, by: Float) = Color.rgb((Color.red(c) * by).toInt().coerceIn(0, 255), (Color.green(c) * by).toInt().coerceIn(0, 255), (Color.blue(c) * by).toInt().coerceIn(0, 255))

    private fun cut(b: Bitmap, shape: Float, edge: Int): Bitmap {
        // A little squeeze keeps the title in; past that the edges go.
        val own = b.width / b.height.toFloat()
        val take = if (shape / own in .80f..1.25f) own else if (shape > own) shape / 1.25f else shape / .80f
        val w = min(b.width.toFloat(), b.height * take)
        val h = min(b.height.toFloat(), w / take)
        val x = (b.width - w) / 2f
        // A little above the middle: where covers keep their title and hero.
        val y = (b.height - h) * .32f
        val ow = if (shape > 1) edge else (edge * shape).toInt()
        val oh = if (shape > 1) (edge / shape).toInt() else edge
        return canvas(ow, oh) { it.drawBitmap(b, Rect(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt()), Rect(0, 0, ow, oh), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private fun text(size: Float, colour: Int = Color.WHITE) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = colour; typeface = bold }

    private fun block(s: String, paint: TextPaint, width: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, lines: Int = 4): StaticLayout =
        StaticLayout.Builder.obtain(s, 0, s.length, paint, max(1, width)).setAlignment(align).setMaxLines(lines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END).build()

    /** A cover for a game with none: its title on its system's colours. */
    private fun printed(game: Game, w: Int, h: Int): Bitmap = canvas(w, h) { c ->
        val hue = (game.title.hashCode().ushr(8) % 360).toFloat()
        val top = Color.HSVToColor(floatArrayOf(hue, .55f, .62f))
        val low = Color.HSVToColor(floatArrayOf((hue + 28) % 360, .70f, .22f))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w * .4f, h.toFloat(), top, low, Shader.TileMode.CLAMP) })
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w * .035f; color = Color.argb(38, 255, 255, 255) }
        for (i in 1..4) c.drawCircle(w * .82f, h * .84f, w * .16f * i, ring)
        val m = w * .08f
        val title = block(game.title, text(min(w, h) * .115f), (w - 2 * m).toInt(), lines = 5)
        c.save(); c.translate(m, h * .13f); title.draw(c); c.restore()
        c.drawText(game.system.name.uppercase(), m, h - m, text(min(w, h) * .042f, Color.argb(200, 255, 255, 255)).apply { letterSpacing = .08f })
    }

    /** A real spine stands, its title from the top down. One scanned lying down is stood up. */
    private fun upright(b: Bitmap): Bitmap = if (b.height >= b.width) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(90f) }, true)

    /** With no scan of it: the cover's own edge goes on round the corner, with the title and the system. */
    private fun spine(game: Game, front: Bitmap, shape: Float): Bitmap {
        val long = 640
        val wide = max(24, (long * shape).toInt())
        val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        val strip = Bitmap.createBitmap(front, 0, 0, max(1, front.width / 14), front.height)
        val edge = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(strip, 3, 40, true), wide, long, true)
        return canvas(wide, long) { c ->
            c.save(); c.scale(-1f, 1f, wide / 2f, 0f); c.drawBitmap(edge, 0f, 0f, soft); c.restore()
            c.drawColor(Color.argb(118, 0, 0, 0))
            c.rotate(90f); c.translate(0f, -wide.toFloat())
            fun middle(p: Paint) = wide / 2f - (p.ascent() + p.descent()) / 2f
            // The system has a dark band of its own at the foot.
            val name = game.system.name.substringBefore(" / ").uppercase()
            val small = text(min(wide * .26f, 20f), Color.argb(225, 255, 255, 255)).apply { letterSpacing = .06f }
            val band = min(small.measureText(name) + long * .05f, long * .36f)
            while (small.measureText(name) > band - long * .03f && small.textSize > 7f) small.textSize -= 1f
            c.drawRect(long - band, 0f, long.toFloat(), wide.toFloat(), Paint().apply { color = Color.argb(120, 0, 0, 0) })
            c.drawText(name, long - band / 2 - small.measureText(name) / 2, middle(small), small)
            val p = text(min(wide * .56f, 46f)).apply { setShadowLayer(4f, 0f, 1.5f, Color.argb(170, 0, 0, 0)) }
            val room = long * .92f - band
            while (p.measureText(game.title) > room && p.textSize > 11f) p.textSize -= 1f
            c.drawText(game.title, long * .04f, middle(p), p)
        }
    }

    /** The box's top edge: the spine's colour, the title, the system. */
    private fun top(game: Game, shape: Float, mean: Int): Bitmap {
        val w = 512
        val h = max(24, (w / shape).toInt())
        return canvas(w, h) { c ->
            c.drawColor(tone(mean, .62f))
            val p = text(min(h * .46f, 38f))
            while (p.measureText(game.title) > w * .88f && p.textSize > 11f) p.textSize -= 1f
            c.drawText(game.title, w * .06f, h / 2f - (p.ascent() + p.descent()) / 2f, p)
        }
    }

    private fun back(game: Game, shape: Float, mean: Int, shot: Bitmap?): Bitmap {
        val h = 420
        val w = (h * shape).toInt()
        return canvas(w, h) { c ->
            c.drawColor(tone(mean, .5f))
            shot?.let { fit(c, it, RectF(w * .1f, h * .1f, w * .9f, h * .55f)) }
            c.save(); c.translate(w * .1f, h * .62f); block(game.title, text(26f), (w * .8f).toInt(), lines = 3).draw(c); c.restore()
        }
    }

    /** The page inside the lid: a screenshot, the title, the system. */
    private fun booklet(game: Game, shape: Float, shot: Bitmap): Bitmap {
        val h = 640
        val w = (h * shape).toInt()
        return canvas(w, h) { c ->
            c.drawColor(Color.rgb(238, 234, 224))
            val m = w * .07f
            val box = RectF(m, m, w - m, m + min((w - 2 * m) * .75f, h * .5f))
            fit(c, shot, box)
            val ink = Color.rgb(44, 42, 48)
            c.save(); c.translate(m, box.bottom + h * .035f)
            val title = block(game.title, text(h * .056f, ink), (w - 2 * m).toInt(), lines = 3)
            title.draw(c)
            c.translate(0f, title.height + h * .015f)
            block(game.system.name, text(h * .036f, Color.rgb(128, 118, 104)), (w - 2 * m).toInt(), lines = 1).draw(c)
            c.restore()
        }
    }

    private fun fit(c: Canvas, b: Bitmap, into: RectF) {
        val k = max(into.width() / b.width, into.height() / b.height)
        val w = into.width() / k
        val h = into.height() / k
        val x = (b.width - w) / 2
        val y = (b.height - h) / 2
        c.drawBitmap(b, Rect(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt()), into, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }
}
