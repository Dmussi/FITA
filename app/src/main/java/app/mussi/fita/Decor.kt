package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import app.mussi.fita.core.Looks
import java.io.File
import kotlin.math.exp

/**
 * What hangs in the room: the poster by the window and the flag on the board.
 * Both are painted into every room at the same place, so another one is laid
 * over them in that room's own light. tools/decor measured where and how.
 */
object Decor {
    /** What white looks like there: on the board, under the lamp, and on the wall. */
    private class Light(val flag: FloatArray, val poster: FloatArray)
    private val lights = mapOf(
        "sunset" to Light(floatArrayOf(.98f, .72f, .64f), floatArrayOf(.60f, .54f, .62f)), "morning" to Light(floatArrayOf(1.12f, .84f, .74f), floatArrayOf(1f, .84f, .80f)),
        "day" to Light(floatArrayOf(1.12f, .94f, .87f), floatArrayOf(1f, .96f, .98f)), "night" to Light(floatArrayOf(.75f, .54f, .53f), floatArrayOf(.25f, .24f, .38f)),
        "rain" to Light(floatArrayOf(.81f, .61f, .57f), floatArrayOf(.40f, .41f, .48f)))
    private const val W = 120; private const val H = 104
    private const val PW = 137; private const val PH = 235

    private fun prefs(c: Context) = c.getSharedPreferences("look", Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.filesDir, Look.key(c, "poster").replace(' ', '_') + ".jpg")

    /** By the country's two letters. Brazil's is the one in the painting. */
    fun flag(c: Context): String = prefs(c).getString("flag", null) ?: "br"
    fun flag(c: Context, code: String) = prefs(c).edit().putString("flag", code).apply()
    /** Those FITA brings along, in assets/posters: 548 by 940. The space one is in the painting. */
    class Poster(val id: String, val name: String)
    val posters = listOf(Poster("surf", "Capy Surf"), Poster("moon", "Capy on the Moon"), Poster("arcade", "Neon Arcade"), Poster("drive", "Sunset Drive"), Poster("temple", "Capy Explorer"), Poster("rain", "Capy Hero"))
    fun picture(c: Context, p: Poster, small: Boolean): Bitmap? = runCatching { c.assets.open("posters/${p.id}.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { if (small) inSampleSize = 8 }) } }.getOrNull()
    /** The one of FITA's own that hangs there. */
    fun ours(c: Context): Poster? = (prefs(c).getString(Look.key(c, "poster ours"), null) ?: Look.theme(c).hang.takeIf { !file(c).isFile })?.let { id -> posters.firstOrNull { it.id == id } }
    fun hang(c: Context, p: Poster) { noPoster(c); prefs(c).edit().putString(Look.key(c, "poster ours"), p.id).apply() }

    /** What the poster shows, or null for the one in the painting. */
    fun poster(c: Context): String? = ours(c)?.name ?: prefs(c).getString(Look.key(c, "poster"), null)?.takeIf { file(c).isFile }
    fun noPoster(c: Context) { prefs(c).edit().remove(Look.key(c, "poster")).remove(Look.key(c, "poster ours")).apply(); file(c).delete() }

    class Flag(val code: String, val name: String, val picture: Bitmap?)
    private var all: List<Flag>? = null
    /** Every flag there is, by name. Off the main thread the first time. */
    @Synchronized fun flags(c: Context): List<Flag> = all ?: c.assets.open("flags/names.txt").bufferedReader().readLines().filter { it.isNotBlank() }.map { l ->
        val (code, name) = l.split('\t'); Flag(code, name, runCatching { c.assets.open("flags/$code.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull())
    }.also { all = it }
    fun flagName(c: Context): String = flag(c).let { f -> c.assets.open("flags/names.txt").bufferedReader().useLines { l -> l.firstOrNull { it.startsWith("$f\t") }?.substringAfter('\t') } ?: "Brazil" }

    /** Hangs [picture] there. One of another shape is shown whole, before itself out of focus. Off the main thread. */
    fun hang(c: Context, picture: Bitmap, name: String) {
        val w = PW * 4; val h = PH * 4; val pen = Paint(Paint.FILTER_BITMAP_FLAG)
        val from = if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false)
        fun at(cover: Boolean): RectF { val a = w / from.width.toFloat(); val b = h / from.height.toFloat(); val k = if (cover) maxOf(a, b) else minOf(a, b); val x = from.width * k; val y = from.height * k; return RectF((w - x) / 2, (h - y) / 2, (w + x) / 2, (h + y) / 2) }
        val made = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val on = Canvas(made).apply { drawColor(Color.rgb(24, 25, 33)) }
        val shape = (from.width / from.height.toFloat()) / (w / h.toFloat())
        if (shape in .75f..1.35f) on.drawBitmap(from, null, at(true), pen)
        else {
            on.drawBitmap(Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(from, 7, 7, true), 64, 64, true), null, at(true), pen); on.drawColor(Color.argb(90, 0, 0, 0))
            on.drawBitmap(from, null, at(false), pen)
        }
        val next = File(c.filesDir, "poster.new"); next.outputStream().use { made.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        check(next.renameTo(file(c))) { "There is no room for the picture." }
        prefs(c).edit().putString(Look.key(c, "poster"), name).remove(Look.key(c, "poster ours")).apply()
    }

    /** Differs when something else hangs there. */
    fun mark(c: Context): String = " ${flag(c)} ${ours(c)?.id ?: if (poster(c) != null) file(c).lastModified() else 0}"
    fun any(c: Context) = Look.theme(c).blank || flag(c) != "br" || poster(c) != null

    private fun tint(l: FloatArray) = ColorMatrixColorFilter(ColorMatrix().apply { setScale(l[0], l[1], l[2], 1f) })
    private fun asset(c: Context, name: String) = c.assets.open("flags/$name").use { BitmapFactory.decodeStream(it)!! }

    /** Lays them over the painted ones in [room], whose name is [id]. */
    fun hangIn(c: Context, room: Bitmap, id: String) {
        val theme = Look.theme(c); if (flag(c) != "br") runCatching { band(c, room, theme) }
        if (theme.blank) return hangOn(c, room, theme)
        val light = lights[id] ?: return; val on = Canvas(room); val (x, y) = theme.cloth
        if (flag(c) != "br") runCatching {
            val f = Bitmap.createScaledBitmap(asset(c, flag(c) + ".webp"), W, W * 3 / 4, true); val cloth = asset(c, "cloth.png")
            val patch = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val p = Canvas(patch)
            p.drawBitmap(f, over(f, theme.flag, x, y), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = tint(light.flag) })
            // Its folds, then its edge and the pins that hold it.
            p.drawBitmap(cloth, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) })
            p.drawBitmap(cloth, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
            on.drawBitmap(patch, x, y, null)
        }
        if (poster(c) != null) runCatching {
            val b = sheet(c)
            // The lamp is to the right and below.
            fun shade(x: Float, y: Float, from: Float) = Paint().apply { val g = (from * 255).toInt(); shader = LinearGradient(0f, 0f, x, y, Color.rgb(g, g, g), Color.WHITE, Shader.TileMode.CLAMP); xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) }
            Canvas(b).apply { drawPaint(shade(PW.toFloat(), 0f, .90f)); drawPaint(shade(0f, PH.toFloat(), .88f)) }
            on.drawBitmap(b, over(b, theme.poster, 0f, 0f), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = tint(FloatArray(3) { light.poster[it] * 1.12f }) })
        }
    }
    /** Up to three colors of the flag that hangs there, in its own order. */
    private fun colors(c: Context): List<Int> = c.assets.open("flags/colors.txt").bufferedReader().useLines { l -> l.first { it.startsWith(flag(c) + "\t") } }.substringAfter('\t').split(' ').map { 0xff000000.toInt() or it.toInt(16) }
    private fun mix(a: Int, b: Int, k: Float): Int {
        fun one(s: Int): Int { val v = (a shr s and 255) * (1 - k) + (b shr s and 255) * k; return v.toInt().coerceIn(0, 255) shl s }
        return (255 shl 24) or one(16) or one(8) or one(0)
    }
    private fun lum(p: Int) = .30f * (p shr 16 and 255) + .59f * (p shr 8 and 255) + .11f * (p and 255)

    /** Where in each room the box of its band.png lies. */
    private val bands = mapOf("bedroom" to (1430 to 448), "arcade" to (1480 to 392), "beach" to (1440 to 462), "space" to (1440 to 458), "video" to (1400 to 444), "winter" to (1482 to 392))

    /** The plush Cappy wears a headband in the flag's colors, lit as the painted green and yellow one is. */
    private fun band(c: Context, room: Bitmap, theme: Looks.Theme) {
        val (x, y) = bands[theme.id] ?: return; val from = mask(c, if (theme.blank) "themes/${theme.id}/band.png" else "flags/band.png"); val w = from.width; val h = from.height
        val m = IntArray(w * h); from.getPixels(m, 0, w, 0, 0, w, h); val px = IntArray(w * h); room.getPixels(px, 0, w, x, y, w, h); val on = colors(c)
        fun middle(of: (Float) -> Boolean) = px.indices.filter { m[it] ushr 24 > 242 && of((m[it] shr 16 and 255) / 255f) }
        val green = middle { it < .45f }; val yellow = middle { it > .55f }; if (green.isEmpty() || yellow.isEmpty()) return
        val dark = green.map { lum(px[it]) }.average().toFloat(); val bright = yellow.map { lum(px[it]) }.average().toFloat()
        // What the light does to a yellow that is known.
        val r = yellow.map { px[it] shr 16 and 255 }.average().toFloat() / 250; val g = yellow.map { px[it] shr 8 and 255 }.average().toFloat() / 205; val light = floatArrayOf(r, g, g * .86f)
        for (i in px.indices) {
            val a = (m[i] ushr 24) / 255f; if (a == 0f) continue
            val at = (m[i] shr 16 and 255) / 255f; val was = dark + (bright - dark) * ((at - .42f) / .16f).coerceIn(0f, 1f); val k = (lum(px[i]) / was).coerceIn(.72f, 1.12f)
            val to = on[(at * on.size).toInt().coerceAtMost(on.lastIndex)]
            fun lit(n: Int, s: Int): Int { val v = (to shr s and 255) * light[n] * k; return v.toInt().coerceIn(0, 255) shl s }
            px[i] = mix(px[i], (255 shl 24) or lit(0, 16) or lit(1, 8) or lit(2, 0), a)
        }
        room.setPixels(px, 0, w, x, y, w, h)
    }

    /** The same for the Cappy who holds the board: hers has three rows of squares. */
    fun dress(c: Context, capy: Bitmap): Bitmap {
        if (flag(c) == "br") return capy
        val made = capy.copy(Bitmap.Config.ARGB_8888, true); val from = mask(c, "flags/board.png"); val w = from.width; val h = from.height; val y = 90
        val m = IntArray(w * h); from.getPixels(m, 0, w, 0, 0, w, h); val px = IntArray(w * h); made.getPixels(px, 0, w, 0, y, w, h); val on = colors(c)
        val rows = if (on.size > 2) on else listOf(on[0], mix(on[0], Color.BLACK, .22f), on.last())
        for (i in px.indices) { val a = (m[i] ushr 24) / 255f; if (a > 0f) px[i] = (px[i] and (255 shl 24)) or (mix(px[i], rows[when (m[i] shr 16 and 255) { in 0..63 -> 0; in 64..191 -> 1; else -> 2 }], a) and 0xffffff) }
        made.setPixels(px, 0, w, 0, y, w, h); return made
    }
    /** A mask: its colors count also where nothing is to be seen. */
    private fun mask(c: Context, name: String) = c.assets.open(name).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPremultiplied = false })!! }

    /** The poster's picture, about as big as it hangs. */
    private fun sheet(c: Context): Bitmap = (ours(c)?.let { picture(c, it, false) } ?: BitmapFactory.decodeFile(file(c).path))!!.let { b ->
        // A frame can be a little wider or narrower than FITA's posters.
        val p = Look.theme(c).poster; val shape = (p[2] - p[0]) / (p[7] - p[1]); val w = minOf(b.width, (b.height * shape).toInt()); val h = minOf(b.height, (b.width / shape).toInt())
        Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h)
    }.let { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(it, PW * 2, PH * 2, true), PW, PH, true).copy(Bitmap.Config.ARGB_8888, true) }

    /** On a white sheet and a white cloth, as if printed there: the painting's own light and folds stay. */
    private fun hangOn(c: Context, room: Bitmap, theme: Looks.Theme) {
        val on = Canvas(room); val print = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        runCatching {
            val f = Bitmap.createScaledBitmap(asset(c, flag(c) + ".webp"), W, W * 3 / 4, true); val cloth = c.assets.open("themes/${theme.id}/cloth.png").use { BitmapFactory.decodeStream(it)!! }; val (x, y) = theme.cloth
            val patch = Bitmap.createBitmap(cloth.width, cloth.height, Bitmap.Config.ARGB_8888); val at = theme.flag; val n = 8; val m = 6
            // Between its corners it hangs a little lower in the middle.
            val net = FloatArray((n + 1) * (m + 1) * 2); var i = 0
            for (r in 0..m) for (q in 0..n) { val u = q / n.toFloat(); val v = r / m.toFloat(); val low = 4 * u * (1 - u) * (theme.sag[0] * (1 - v) + theme.sag[1] * v)
                for (k in 0..1) net[i++] = (at[k] * (1 - u) + at[2 + k] * u) * (1 - v) + (at[6 + k] * (1 - u) + at[4 + k] * u) * v - (if (k == 0) x else y - low) }
            Canvas(patch).apply {
                drawBitmapMesh(f, n, m, net, 0, null, 0, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = tint(floatArrayOf(1.08f, 1.10f, 1.12f)) })
                drawBitmap(cloth, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER)
            }
            on.drawBitmap(patch, x, y, Paint().apply { xfermode = print })
        }
        runCatching { val b = sheet(c); on.drawBitmap(b, over(b, theme.poster, 0f, 0f), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { xfermode = print }) }
    }

    private fun over(b: Bitmap, at: FloatArray, x: Float, y: Float) = Matrix().apply {
        val w = b.width.toFloat(); val h = b.height.toFloat()
        setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, FloatArray(8) { at[it] - if (it % 2 == 0) x else y }, 0, 4)
    }

    /**
     * The same in the room out of focus: what changed in the sharp one, blurred
     * as that room was, on top of it.
     */
    fun blurIn(soft: Bitmap, plain: Bitmap, hung: Bitmap, far: Float) {
        val w = soft.width; val h = soft.height
        fun small(b: Bitmap) = IntArray(w * h).also { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, w * 2, h * 2, true), w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
        val a = small(plain); val b = small(hung); val r = (far * 3).toInt()
        val k = FloatArray(r + 1) { exp(-it * it / (2 * far * far)) }; val sum = k[0] + 2 * (1..r).sumOf { k[it].toDouble() }.toFloat(); for (i in k.indices) k[i] /= sum
        val px = IntArray(w * h); soft.getPixels(px, 0, w, 0, 0, w, h); val out = Array(3) { FloatArray(w * h) }
        for ((n, shift) in intArrayOf(16, 8, 0).withIndex()) {
            val d = FloatArray(w * h) { ((b[it] shr shift and 255) - (a[it] shr shift and 255)).toFloat() }; val mid = FloatArray(w * h)
            // Most of the room is as it was.
            for (y in 0 until h) for (x in 0 until w) { val v = d[y * w + x]; if (v != 0f) for (i in -r..r) if (x + i in 0 until w) mid[y * w + x + i] += v * k[if (i < 0) -i else i] }
            for (y in 0 until h) for (x in 0 until w) { val v = mid[y * w + x]; if (v != 0f) for (i in -r..r) if (y + i in 0 until h) out[n][(y + i) * w + x] += v * k[if (i < 0) -i else i] }
        }
        fun one(i: Int, n: Int, shift: Int): Int { val v = (px[i] shr shift and 255) + out[n][i]; return v.toInt().coerceIn(0, 255) shl shift }
        for (i in px.indices) px[i] = (255 shl 24) or one(i, 0, 16) or one(i, 1, 8) or one(i, 2, 0)
        soft.setPixels(px, 0, w, 0, 0, w, h)
    }
}
