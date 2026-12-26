package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import app.mussi.fita.core.Capy
import app.mussi.fita.core.Company
import app.mussi.fita.core.Pet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Cappy in her room on the second screen, while a game is on the first. She is
 * drawn only as often as she needs, because the game needs the device.
 */
@SuppressLint("ViewConstructor")
class CompanyView(context: Context, private val company: Company, private val said: (String?) -> Unit) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(150, 0, 0, 0), Color.TRANSPARENT), null, Shader.TileMode.CLAMP) }
    private val from = Rect(); private val to = RectF()
    private fun <T> asset(name: String, use: (java.io.InputStream) -> T): T? = runCatching { context.assets.open(name).use(use) }.getOrNull()
    private val room = runCatching { Look.open(context, false).use { BitmapFactory.decodeStream(it) } }.getOrNull()
    private val steps: Bitmap? = asset("steps.webp") { BitmapFactory.decodeStream(it) }
    private val items: Bitmap? = asset("petitems.webp") { BitmapFactory.decodeStream(it) }
    private fun item(i: Pet.Item): Bitmap? = items?.let { all -> val c = all.width / 8; Bitmap.createBitmap(all, i.ordinal % 8 * c, i.ordinal / 8 * c, c, c) }
    private val heart = item(Pet.Item.HEART); private val star = item(Pet.Item.STAR); private val coin = item(Pet.Item.COIN)
    /** The pose she is in; the ones before it are let go. */
    private var pose: Pet.Pose? = null
    private var picture: Bitmap? = null
    private fun picture(p: Pet.Pose): Bitmap? {
        if (p != pose) { pose = p; picture = asset("pet.webp") { s -> @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(s, false)?.let { all -> val c = all.width / 4; val x = p.ordinal % 4 * c; val y = p.ordinal / 4 * c; all.decodeRegion(Rect(x, y, x + c, y + c), null).also { all.recycle() } } } }
        return picture
    }
    private var last = 0L
    private var night = 0f
    private var hearts = 0L
    private var stars = 0L; private var cheered = company.cheers
    private var line: String? = null
    private val ground get() = height * .86f
    private val tall get() = min(height * .50f, width * .46f)
    private val again = Runnable { invalidate() }

    /** A finger came down: on her, or somewhere she can go. */
    fun touch(x: Float, y: Float) {
        val on = y > ground - tall * 1.05f && y < ground + tall * .1f
        if (company.touch(if (on) x / width else if (y > ground - tall * .3f) x / width else return, tall * .42f / width)) hearts = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        removeCallbacks(again)
        val now = SystemClock.uptimeMillis(); val dt = if (last == 0L) 0f else min(.5f, (now - last) / 1000f); last = now
        company.step(dt)
        if (company.says != line) { line = company.says; val l = line; post { said(l) } }
        if (company.cheers != cheered) { cheered = company.cheers; stars = now }
        val w = width.toFloat(); val h = height.toFloat()
        room?.let { r -> val k = max(w / r.width, h / r.height); to.set((w - r.width * k) / 2, h - r.height * k, (w + r.width * k) / 2, h); c.drawBitmap(r, null, to, paint) }
        night += ((if (company.asleep) 1f else 0f) - night) * min(1f, dt * 1.5f)
        c.drawColor(Color.argb((70 + 100 * night).toInt(), 8, 10, 28))
        val x = company.x * w; val t = company.time; val p = company.pose
        c.save(); c.translate(x, ground - tall * .012f); c.scale(tall * .46f, tall * .46f * .16f); c.drawCircle(0f, 0f, 1f, shade); c.restore()
        if (p == null) steps?.let { s ->
            // By the way she went, so a foot on the ground stays where it is.
            val n = s.width / Capy.COLUMNS; val size = tall * .98f / Capy.STEPS_TALL
            val i = if (company.running) 2 * Capy.COLUMNS + Capy.runFrame(t) else Capy.walkFrame(company.way * w / tall)
            from.set(i % Capy.COLUMNS * n, i / Capy.COLUMNS * n, (i % Capy.COLUMNS + 1) * n, (i / Capy.COLUMNS + 1) * n)
            c.save(); c.translate(x, ground); c.scale(company.facing, 1f)
            to.set(-size / 2, -size * Capy.STEPS_FEET, size / 2, size * (1 - Capy.STEPS_FEET)); c.drawBitmap(s, from, to, paint); c.restore()
        } else picture(p)?.let { b ->
            val s = tall / FEET
            val land = if (t < .35f) sin(t / .35f * PI.toFloat()) * .07f else 0f
            val up = if (p == Pet.Pose.HURRAY || p == Pet.Pose.KICK || p == Pet.Pose.JUMP || p == Pet.Pose.DANCE) abs(sin(t * 6f)) * tall * .06f else 0f
            val turn = when (p) { Pet.Pose.WAVE, Pet.Pose.LOVED, Pet.Pose.HUG, Pet.Pose.THUMB, Pet.Pose.TROPHY -> sin(t * 5f) * 1.8f; Pet.Pose.DANCE -> sin(t * 8f) * 7f; Pet.Pose.GAME, Pet.Pose.BALL, Pet.Pose.MELON -> sin(t * 3f) * 1.1f; else -> 0f }
            val breath = 1f + sin(now % 100_000 / 1000f * if (company.asleep) 1.6f else 2.6f) * .012f
            c.save(); c.translate(x, ground - up); c.rotate(turn)
            // Her Zs are letters: they never read backwards.
            c.scale((1f + land) * if (p == Pet.Pose.SLEEP) 1f else if (p == Pet.Pose.DANCE && t % 1.6f > .8f) -company.facing else company.facing, breath * (1f - land))
            to.set(-s / 2, -s * FEET, s / 2, s * (1 - FEET)); c.drawBitmap(b, null, to, paint); c.restore()
        }
        // Hearts for a while after she was petted.
        val since = (now - hearts) / 1000f
        if (hearts != 0L && since < 1.9f) heart?.let { b -> for (k in 0 until 3) {
            val f = (since - k * .2f) / 1.4f; if (f <= 0f || f >= 1f) continue
            val s = tall * (.13f + .03f * k); val hx = x + (k - 1) * tall * .3f + sin(f * 8f) * s * .15f; val hy = ground - tall * (.8f + .4f * f)
            paint.alpha = (255 * min(1f, f * 8f) * (1f - max(0f, f - .6f) / .4f)).toInt(); to.set(hx - s / 2, hy - s / 2, hx + s / 2, hy + s / 2); c.drawBitmap(b, null, to, paint); paint.alpha = 255
        } }
        // Stars and coins go up around her when something was unlocked.
        val lit = (now - stars) / 1000f
        if (stars != 0L && lit < 4.6f) for (k in 0 until 14) {
            val f = (lit - k * .2f) / 1.9f; if (f <= 0f || f >= 1f) continue
            val b = (if (k % 3 == 2) coin else star) ?: continue
            val side = (k * 5 % 14) / 13f * 2 - 1; val s = tall * (.11f + .03f * (k % 3)); val sx = x + side * tall * (.45f + .2f * f); val sy = ground - tall * (.25f + .15f * (k % 4) + .75f * f)
            paint.alpha = (255 * min(1f, f * 8f) * (1f - max(0f, f - .6f) / .4f)).toInt(); c.save(); c.rotate(side * 40f * f, sx, sy); to.set(sx - s / 2, sy - s / 2, sx + s / 2, sy + s / 2); c.drawBitmap(b, null, to, paint); c.restore(); paint.alpha = 255
        }
        if (isShown) postDelayed(again, (company.pace * 1000).toLong()) else last = 0L
    }

    override fun onVisibilityAggregated(seen: Boolean) { super.onVisibilityAggregated(seen); if (seen) { last = 0L; invalidate() } else removeCallbacks(again) }
    override fun onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow() }

    private companion object {
        /** Where the ground is in a pose's cell. */
        const val FEET = 424f / 448f
    }
}
