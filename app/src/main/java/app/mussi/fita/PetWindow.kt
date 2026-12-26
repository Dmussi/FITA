package app.mussi.fita

import android.app.Activity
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
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import app.mussi.fita.core.Capy
import app.mussi.fita.core.Catch
import app.mussi.fita.core.Pet
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Cappy as she was left. */
object PetHome {
    private fun file(c: Context) = File(c.filesDir, "cappy.json")
    fun load(c: Context): Pet = runCatching {
        val o = JSONObject(file(c).readText()); fun f(n: String) = o.getDouble(n).toFloat()
        Pet(f("food"), f("joy"), f("rest"), f("clean"), o.getInt("coins"), f("love"), o.getLong("at"), o.getBoolean("asleep"), o.getLong("paid"), o.getLong("gift"), o.optLong("gameDay"), o.optInt("gameCoins"),
            o.optString("wardrobe").split(' ').mapNotNull(::outfit).toMutableSet(), outfit(o.optString("wears")))
    }.getOrElse { Pet(at = System.currentTimeMillis()) }
    private fun outfit(name: String) = Pet.Outfit.entries.firstOrNull { it.name == name }
    fun keep(c: Context, p: Pet) { runCatching {
        val next = File(c.filesDir, "cappy.new")
        next.writeText(JSONObject().put("food", p.food).put("joy", p.joy).put("rest", p.rest).put("clean", p.clean).put("coins", p.coins).put("love", p.love).put("at", p.at).put("asleep", p.asleep)
            .put("paid", p.paid).put("gift", p.giftDay).put("gameDay", p.gameDay).put("gameCoins", p.gameCoins)
            .put("wardrobe", p.wardrobe.joinToString(" ") { it.name }).put("wears", p.wears?.name ?: "").toString())
        next.renameTo(file(c))
    } }
}

/** Where she is drawn: her on the bed in front of the room, what flies about her, and the treats she catches. */
class CapyRoom(context: Context) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val from = Rect(); private val to = RectF()
    private fun <T> asset(name: String, use: (java.io.InputStream) -> T): T? = runCatching { context.assets.open(name).use(use) }.getOrNull()
    private val room = runCatching { Look.open(context, false).use { BitmapFactory.decodeStream(it) } }.getOrNull()
    val items: Bitmap? = asset("petitems.webp") { BitmapFactory.decodeStream(it) }
    @Suppress("DEPRECATION") private val poses = asset("pet.webp") { BitmapRegionDecoder.newInstance(it, false) }
    private val steps: Bitmap? = asset("steps.webp") { BitmapFactory.decodeStream(it) }
    private val ready = HashMap<Pet.Pose, Bitmap>()
    /** A small one of her, for a button. */
    fun small(p: Pet.Pose): Bitmap? = picture(p)?.let { Bitmap.createScaledBitmap(it, 144, 144, true) }
    private fun picture(p: Pet.Pose): Bitmap? = ready[p] ?: runCatching { val c = poses!!.width / 4; val x = p.ordinal % 4 * c; val y = p.ordinal / 4 * c; poses.decodeRegion(Rect(x, y, x + c, y + c), null) }.getOrNull()?.also { ready[p] = it }

    /** How far up from the lower edge she sits, in pixels. */
    var floor = 0f
    private var pose = Pet.Pose.STAND
    private var since = 0L
    private var night = 0f
    var asleep = false
    private var last = 0L

    private class Bit(val item: Pet.Item, var x: Float, var y: Float, val dx: Float, val dy: Float, val size: Float, val born: Long, val lives: Float)
    private val bits = ArrayList<Bit>()
    private var snack: Pet.Item? = null
    private var thrown = 0L

    /** The game, while it is played. */
    var game: Catch? = null

    fun show(p: Pet.Pose) { if (p != pose) { pose = p; since = SystemClock.uptimeMillis() }; invalidate() }
    /** Something to eat goes to her mouth. */
    fun feed(i: Pet.Item) { snack = i; thrown = SystemClock.uptimeMillis(); invalidate() }
    private val tall get() = (height - floor) * .77f

    fun float(i: Pet.Item, n: Int) {
        val now = SystemClock.uptimeMillis(); val s = tall
        for (k in 0 until n) { val a = (k + .5f) / n * 2 - 1; bits += Bit(i, width / 2f + a * s * .42f, height - floor - s * (.45f + .3f * (1 - abs(a))), a * s * .12f, -s * .34f, s * (.10f + .03f * (k % 3)), now + k * 90L, 1.5f) }
        invalidate()
    }

    private fun item(c: Canvas, i: Pet.Item, x: Float, y: Float, size: Float, seen: Float = 1f, turn: Float = 0f) {
        val all = items ?: return; val s = all.width / 8
        from.set(i.ordinal % 8 * s, i.ordinal / 8 * s, (i.ordinal % 8 + 1) * s, (i.ordinal / 8 + 1) * s); to.set(x - size / 2, y - size / 2, x + size / 2, y + size / 2)
        paint.alpha = (seen.coerceIn(0f, 1f) * 255).toInt(); c.save(); c.rotate(turn, x, y); c.drawBitmap(all, from, to, paint); c.restore(); paint.alpha = 255
    }

    private fun shadow(c: Canvas, x: Float, y: Float, wide: Float, seen: Float) {
        c.save(); c.translate(x, y); c.scale(1f, .16f)
        shade.shader = RadialGradient(0f, 0f, wide, intArrayOf(Color.argb((150 * seen).toInt(), 0, 0, 0), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, wide, shade); c.restore()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val dt = if (last == 0L) 0f else min(.05f, (now - last) / 1000f); last = now
        val w = width.toFloat(); val h = height.toFloat()
        room?.let { r ->
            val k = max(w / r.width, h / r.height); val rw = r.width * k; val rh = r.height * k
            to.set((w - rw) / 2, h - rh, (w + rw) / 2, h); c.drawBitmap(r, null, to, paint)
        }
        night += ((if (asleep) 1f else 0f) - night) * min(1f, dt * 2.5f)
        // The room steps back a little, so she stands out.
        c.drawColor(Color.argb((60 + 90 * night).toInt(), 8, 10, 28))
        val ground = h - floor
        val g = game
        if (g != null) play(c, g, dt, w, ground) else self(c, now, w, ground)
        val it = bits.iterator()
        while (it.hasNext()) {
            val b = it.next(); val t = (now - b.born) / 1000f / b.lives
            if (t >= 1f) it.remove() else if (t >= 0f) item(c, b.item, b.x + b.dx * t + sin(t * 9f) * b.size * .15f, b.y + b.dy * t, b.size * (.7f + .3f * min(1f, t * 5f)), min(1f, t * 8f) * (1f - max(0f, t - .6f) / .4f))
        }
        if (isShown) postInvalidateOnAnimation() else last = 0L
    }

    private fun self(c: Canvas, now: Long, w: Float, ground: Float) {
        val b = picture(pose) ?: return
        val t = (now - since) / 1000f; val s = tall / FEET
        // Each new pose lands with a little squash.
        val land = if (t < .35f) sin(t / .35f * PI.toFloat()) * .07f else 0f
        val lively = pose in JUMPY
        val up = if (lively) abs(sin(t * 6f)) * tall * .06f else 0f
        val turn = when (pose) { Pet.Pose.WAVE, Pet.Pose.LOVED, Pet.Pose.HUG, Pet.Pose.THUMB, Pet.Pose.TROPHY -> sin(t * 5f) * 1.8f; Pet.Pose.DANCE -> sin(t * 8f) * 7f; Pet.Pose.MELON, Pet.Pose.GAME, Pet.Pose.BALL -> sin(t * 9f) * 1.1f; else -> 0f }
        val breath = 1f + sin(now % 100_000 / 1000f * if (pose == Pet.Pose.SLEEP) 1.6f else 2.6f) * .010f
        shadow(c, w / 2, ground - tall * .012f, tall * .46f * (1f - up / tall * 2), 1f)
        c.save(); c.translate(w / 2, ground - up); c.rotate(turn); c.scale(1f + land, breath * (1f - land))
        to.set(-s / 2, -s * FEET, s / 2, s * (1 - FEET)); c.drawBitmap(b, null, to, paint); c.restore()
        snack?.let { i ->
            val f = (now - thrown) / 450f
            if (f >= 1f) snack = null else item(c, i, w * (.22f + .28f * f), ground - tall * (.1f + .52f * f) - sin(f * PI.toFloat()) * tall * .25f, tall * (.24f - .10f * f), 1f, f * 200f)
        }
    }

    private fun play(c: Canvas, g: Catch, dt: Float, w: Float, ground: Float) {
        val got = g.step(dt); val now = SystemClock.uptimeMillis()
        val size = ground * .42f
        for (f in got) { val s = Catch.points(f.item); bits += Bit(if (s > 1) Pet.Item.STAR else Pet.Item.HEART, f.x * w, ground * Catch.MOUTH, 0f, -ground * .2f, ground * .08f, now, .7f); post { Sounds.play(if (s > 1) Sounds.Of.COIN else Sounds.Of.TICK) } }
        shadow(c, g.x * w, ground, size * .36f, 1f)
        steps?.let { s ->
            val n = s.width / Capy.COLUMNS; val i = if (g.running) 2 * Capy.COLUMNS + Capy.runFrame(now % 1_000_000 / 1000f) else Capy.STAND
            from.set(i % Capy.COLUMNS * n, i / Capy.COLUMNS * n, (i % Capy.COLUMNS + 1) * n, (i / Capy.COLUMNS + 1) * n)
            c.save(); c.translate(g.x * w, ground); c.scale(g.facing, 1f)
            to.set(-size / 2, -size * Capy.STEPS_FEET, size / 2, size * (1 - Capy.STEPS_FEET)); c.drawBitmap(s, from, to, paint); c.restore()
        }
        for (f in g.falling) item(c, f.item, f.x * w, f.y * ground, ground * .12f, 1f, f.turn)
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); runCatching { poses?.recycle() } }

    private companion object {
        /** Where the ground is in a pose's cell. */
        const val FEET = 424f / 448f
        val JUMPY = setOf(Pet.Pose.HURRAY, Pet.Pose.KICK, Pet.Pose.JUMP, Pet.Pose.DANCE)
    }
}

/** A visit to Cappy: feed her, play, bathe her, let her sleep. */
class PetWindow(private val activity: Activity, played: Long) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private class Tile(val item: Pet.Item, val name: String, val note: String, val dull: Boolean, val pose: Pet.Pose? = null, val does: () -> Unit)
    private enum class Row { HOME, FOOD, PLAY, DRESS }

    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val pet = PetHome.load(activity)
    private val room = CapyRoom(activity)
    private val level = Glass.text(activity, 13f, Glass.MUTED)
    private val coins = Glass.text(activity, 18f, bold = true)
    private val toward = bar(Color.rgb(255, 205, 80))
    private val bars = Pet.Need.entries.associateWith { bar(COLOURS[it.ordinal]) }
    private val says = Glass.text(activity, 17f, bold = true).apply { gravity = Gravity.CENTER; background = Glass.panel(activity, 18); setPadding(dp(20), dp(11), dp(20), dp(11)); maxWidth = min(dp(420), activity.resources.displayMetrics.widthPixels - dp(424)); setLineSpacing(0f, 1.15f) }
    private val strip = LinearLayout(activity).apply { gravity = Gravity.CENTER }
    private val hints = Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(7), 0, dp(3)); setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xB0000000.toInt()) }
    private val foot = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(12), 0, dp(12), dp(6)) }
    private val stats: LinearLayout

    private var row = Row.HOME
    private var tiles: List<Tile> = emptyList()
    private var lit = 0
    /** Until when she is busy, and until when a message stays. */
    private var acting = 0L
    private var message = 0L
    private var left = false; private var right = false

    private fun bar(colour: Int) = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(colour) }

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stats = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity, 20); setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL; addView(Glass.text(activity, 20f, bold = true).apply { text = "Cappy" }, LinearLayout.LayoutParams(0, -2, 1f)); addView(level) })
            addView(toward, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8); bottomMargin = dp(8) })
            for ((n, b) in bars) addView(LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL; addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = n.label }, LinearLayout.LayoutParams(dp(42), -2)); addView(b, LinearLayout.LayoutParams(0, dp(8), 1f)) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        }
        val purse = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; background = Glass.panel(activity, 18); setPadding(dp(10), dp(6), dp(16), dp(6))
            addView(ImageView(activity).apply { setImageBitmap(icon(Pet.Item.COIN)) }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(8) }); addView(coins)
        }
        val close = Glass.text(activity, 16f, bold = true).apply { text = "✕"; gravity = Gravity.CENTER; background = Glass.panel(activity, 18); setOnClickListener { dismiss() } }
        foot.addView(strip); foot.addView(hints)
        room.setOnTouchListener { _, e -> touch(e); true }
        setContentView(FrameLayout(activity).apply {
            addView(room, FrameLayout.LayoutParams(-1, -1))
            addView(stats, FrameLayout.LayoutParams(dp(190), -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(16), dp(14), 0, 0) })
            addView(LinearLayout(activity).apply { addView(purse, LinearLayout.LayoutParams(-2, dp(42)).apply { rightMargin = dp(8) }); addView(close, LinearLayout.LayoutParams(dp(42), dp(42))) }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(14), dp(16), 0) })
            addView(says, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(14) })
            addView(foot, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }, ViewGroup.LayoutParams(-1, -1))
        foot.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> if (room.game == null) room.floor = v.height + dp(6).toFloat() }
        setOnDismissListener { room.removeCallbacks(clock); room.game = null; pet.pass(System.currentTimeMillis()); PetHome.keep(activity, pet) }

        val before = pet.at
        pet.pass(System.currentTimeMillis())
        val earned = pet.earn(played); val gift = pet.gift(today()); val won = Rewards.collect(activity); pet.coins += won.coins
        if (Rewards.badges(activity).isNotEmpty()) pet.wardrobe += Pet.Outfit.MEDAL
        PetHome.keep(activity, pet)
        val news = listOfNotNull(if (earned > 0) "+$earned ${if (earned == 1) "coin" else "coins"} for playing" else null, if (gift > 0) "+$gift from today's present" else null).plus(won.news).joinToString("  ·  ")
        if (!pet.asleep) { pose(if (won.coins > 0) Pet.Pose.TROPHY else Pet.Pose.WAVE, 2.4f) }
        if (news.isNotEmpty()) { say(news, 4.5f); room.post { room.float(if (gift > 0) Pet.Item.GIFT else Pet.Item.COIN, 3); Sounds.play(Sounds.Of.COIN) } } else if (pet.at - before > 20 * 3_600_000L) say("Cappy is so happy to see you!", 3f)
        to(Row.HOME)
    }

    override fun show() { super.show(); clock.run() }

    private fun today() = java.time.LocalDate.now().toEpochDay()
    private fun icon(i: Pet.Item): Bitmap? = room.items?.let { val s = it.width / 8; Bitmap.createBitmap(it, i.ordinal % 8 * s, i.ordinal / 8 * s, s, s) }

    // ---- Every second -----------------------------------------------------------

    private val clock: Runnable = object : Runnable {
        override fun run() {
            if (room.game == null) {
                val slept = pet.asleep
                pet.pass(System.currentTimeMillis()); if (slept) pet.doze(.5f)
                if (slept && !pet.asleep) { pose(Pet.Pose.HURRAY, 2f); say("Cappy is wide awake!", 2.5f); to(Row.HOME) }
                settle()
            }
            room.postDelayed(this, 500)
        }
    }

    private fun settle() {
        val now = SystemClock.uptimeMillis()
        if (now > acting) room.show(pet.mood())
        if (now > message) says.text = pet.words()
        room.asleep = pet.asleep
        level.text = "Level ${pet.level}"; coins.text = "${pet.coins}"
        toward.progress = (pet.toward * 1000).toInt()
        for ((n, b) in bars) b.progress = (pet.of(n) * 10).toInt()
    }

    private fun say(what: String, seconds: Float) { says.text = what; message = SystemClock.uptimeMillis() + (seconds * 1000).toLong() }
    private fun pose(p: Pet.Pose, seconds: Float) { room.show(p); acting = SystemClock.uptimeMillis() + (seconds * 1000).toLong() }

    // ---- What there is to do ------------------------------------------------------

    private fun to(where: Row, at: Int = 0) {
        row = where; lit = at
        fun act(a: Pet.Act) = Tile(a.item, a.label, if (a.level > pet.level) "Level ${a.level}" else if (a.price > 0) "${a.price} coins" else if (Pet.Need.FOOD in a.gives) "Free" else "", a.level > pet.level || a.price > pet.coins) { does(a) }
        tiles = when (where) {
            Row.HOME -> listOf(Tile(Pet.Item.BOWL, "Feed", "", pet.asleep) { if (awake()) to(Row.FOOD) }, Tile(Pet.Item.PAD, "Play", "", pet.asleep) { if (awake()) to(Row.PLAY) }, Tile(Pet.Item.SOAP, "Bath", "", pet.asleep) { does(Pet.Act.BATH) },
                Tile(Pet.Item.PILLOW, if (pet.asleep) "Wake Up" else "Sleep", "", false) { sleep() }, Tile(Pet.Item.HEART, "Cuddle", "", pet.asleep) { does(Pet.Act.CUDDLE) }, Tile(Pet.Item.GIFT, "Dress Up", "", pet.asleep, pet.wears?.pose ?: Pet.Pose.KING) { if (awake()) to(Row.DRESS) })
            Row.FOOD -> listOf(Pet.Act.MELON, Pet.Act.DRINK, Pet.Act.POPCORN, Pet.Act.BURGER).map(::act)
            Row.PLAY -> listOf(Tile(Pet.Item.STAR, "Catch Treats", "Earn coins", pet.rest < 15f) { start() }) + listOf(Pet.Act.BALL, Pet.Act.FOOTBALL, Pet.Act.VIDEO, Pet.Act.SUN).map { a -> act(a).let { if (a == Pet.Act.SUN) Tile(Pet.Item.MUSIC, it.name, it.note, it.dull, null, it.does) else it } }
            Row.DRESS -> listOf(Tile(Pet.Item.HEART, "Just Cappy", if (pet.wears == null) "On" else "Yours", false, Pet.Pose.STAND) { wear(null) }) + Pet.Outfit.entries.map { o ->
                Tile(Pet.Item.HEART, o.label, if (pet.wears == o) "On" else if (o in pet.wardrobe) "Yours" else if (o.price == 0) "Club badge" else "${o.price} coins", o !in pet.wardrobe && (o.price == 0 || o.price > pet.coins), o.pose) { wear(o) } }
        }
        strip.removeAllViews()
        for ((i, t) in tiles.withIndex()) strip.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(6), dp(8), dp(6), dp(8)); alpha = if (t.dull) .5f else 1f
            addView(ImageView(activity).apply { setImageBitmap(t.pose?.let(room::small) ?: icon(t.item)) }, LinearLayout.LayoutParams(dp(if (where == Row.DRESS) 54 else 40), dp(if (where == Row.DRESS) 54 else 40)))
            addView(Glass.text(activity, 13f, bold = true).apply { text = t.name; maxLines = 1; gravity = Gravity.CENTER; setPadding(0, dp(5), 0, 0) })
            if (where != Row.HOME) addView(Glass.text(activity, 11f, Glass.MUTED).apply { text = t.note.ifEmpty { " " }; maxLines = 1; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) })
            setOnClickListener { lit = i; light(); t.does() }
        }, LinearLayout.LayoutParams(min(dp(94), (activity.resources.displayMetrics.widthPixels - dp(24)) / tiles.size - dp(8)), -2).apply { setMargins(dp(4), 0, dp(4), 0) })
        hints.text = if (where == Row.HOME) "A  Choose     Y  Cuddle     B  Back to the shelf" else "A  Choose     B  Back"
        light()
    }

    private fun light() {
        for (i in 0 until strip.childCount) strip.getChildAt(i).background = Glass.panel(activity, 16).apply { if (i == lit) setStroke(dp(2), Glass.MINT) }
    }

    private fun awake(): Boolean { if (pet.asleep) { say("Shh, she's sleeping.", 2f); return false }; return true }

    private fun does(a: Pet.Act) {
        if (room.game != null || SystemClock.uptimeMillis() < acting && a != Pet.Act.CUDDLE) return
        pet.refuses(a)?.let { say(it, 2.5f); return }
        val up = pet.give(a); PetHome.keep(activity, pet)
        val food = Pet.Need.FOOD in a.gives
        if (food) { room.feed(a.item); room.show(Pet.Pose.SIT); acting = SystemClock.uptimeMillis() + 10_000; room.postDelayed({ if (isShowing) pose(a.pose, a.seconds) }, 430) } else pose(a.pose, a.seconds)
        when (a) { Pet.Act.CUDDLE, Pet.Act.BALL, Pet.Act.FOOTBALL -> Sounds.play(Sounds.Of.SQUEAK); Pet.Act.BATH -> Sounds.play(Sounds.Of.SPLASH); else -> if (food) Sounds.play(Sounds.Of.MUNCH, 450) }
        when (a) { Pet.Act.CUDDLE -> room.float(Pet.Item.HEART, 5); Pet.Act.BATH -> room.float(Pet.Item.SOAP, 6); Pet.Act.SUN -> room.float(Pet.Item.MUSIC, 3); else -> room.postDelayed({ if (isShowing) room.float(Pet.Item.HEART, 2) }, 900) }
        grown(up, a.seconds); settle(); to(row, lit)
    }

    /** What she tries on: once more, and it's bought. */
    private var tried: Pet.Outfit? = null
    private fun wear(o: Pet.Outfit?) {
        if (SystemClock.uptimeMillis() < acting && tried == null) return
        if (o == null || o in pet.wardrobe) {
            tried = null; pet.wears = o; PetHome.keep(activity, pet); room.show(o?.pose ?: Pet.Pose.STAND); acting = 0; Sounds.play(Sounds.Of.SQUEAK); say(if (o == null) "Just Cappy!" else "${o.label}! Looking good.", 2.5f)
        } else if (o.price == 0) { pose(o.pose, 3f); say("Beat a game of the month to win this one. See Menu > Community.", 4f) }
        else if (o.price > pet.coins) { tried = null; pose(o.pose, 3f); say("${o.label}: ${o.price} coins. Play and unlock achievements to earn some.", 4f) }
        else if (tried != o) { tried = o; pose(o.pose, 6f); say("${o.label} for ${o.price} coins? Press again to buy it.", 6f); return }
        else { tried = null; pet.buy(o); PetHome.keep(activity, pet); acting = 0; room.show(o.pose); room.float(Pet.Item.STAR, 6); Sounds.play(Sounds.Of.COIN); say("It's hers! She loves it.", 3.5f) }
        settle(); to(Row.DRESS, lit)
    }

    private fun grown(up: Boolean, after: Float) {
        if (!up) return
        val new = Pet.Act.entries.filter { it.level == pet.level }.joinToString { it.label }
        room.postDelayed({ if (isShowing && room.game == null) { pose(Pet.Pose.TROPHY, 3f); Sounds.play(Sounds.Of.LEVEL); room.float(Pet.Item.STAR, 7); say("Level ${pet.level}!" + if (new.isEmpty()) "" else "  New: $new", 4.5f); to(row, lit) } }, (after * 1000).toLong() + 100)
    }

    private fun sleep() {
        if (SystemClock.uptimeMillis() < acting) return
        if (!pet.asleep && pet.rest > 95f) { say("She isn't tired at all.", 2.5f); return }
        pet.asleep = !pet.asleep; PetHome.keep(activity, pet)
        if (!pet.asleep) pose(Pet.Pose.WAVE, 1.8f)
        settle(); to(Row.HOME, 3)
    }

    // ---- Catching treats ------------------------------------------------------------

    private fun start() {
        if (SystemClock.uptimeMillis() < acting) return
        if (pet.rest < 15f) { say("She's too sleepy for that.", 2.5f); return }
        val g = Catch(); left = false; right = false
        strip.visibility = View.GONE; stats.visibility = View.GONE; hints.text = "◀ ▶  Run, or slide a finger     B  Stop"
        room.floor = dp(30).toFloat(); room.game = g
        message = Long.MAX_VALUE
        val tick = object : Runnable { override fun run() {
            if (room.game !== g) return
            if (g.over) return end(g)
            says.text = "${g.score} ${if (g.score == 1) "point" else "points"}     ${kotlin.math.ceil(g.left).toInt()} s"; room.postDelayed(this, 100)
        } }
        tick.run()
    }

    private fun end(g: Catch) {
        room.game = null; strip.visibility = View.VISIBLE; stats.visibility = View.VISIBLE; message = 0
        room.floor = foot.height + dp(6).toFloat()
        if (g.score > 0) {
            val (n, up) = pet.caught(g.score, today()); PetHome.keep(activity, pet)
            pose(if (g.score >= 15) Pet.Pose.DANCE else Pet.Pose.JUMP, 2.6f); if (n > 0) { room.float(Pet.Item.COIN, n); Sounds.play(Sounds.Of.COIN) }
            say("${g.score} points!  " + if (n > 0) "+$n ${if (n == 1) "coin" else "coins"}" else if (g.score >= 5) "No more coins today, but so much fun" else "", 4f); grown(up, 2.6f)
        }
        settle(); to(Row.PLAY)
    }

    private fun touch(e: MotionEvent) {
        val g = room.game
        if (g != null) { g.goal = if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) null else e.x / room.width; return }
        // A finger on her is a cuddle.
        if (e.actionMasked == MotionEvent.ACTION_DOWN && abs(e.x - room.width / 2f) < room.width * .16f && e.y > room.height * .2f) does(Pet.Act.CUDDLE)
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        val g = room.game
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> if (g != null) { left = down; g.way = way() } else if (down && lit > 0) { lit--; light() }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> if (g != null) { right = down; g.way = way() } else if (down && lit < tiles.size - 1) { lit++; light() }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {}
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first && g == null) tiles.getOrNull(lit)?.does?.invoke()
            KeyEvent.KEYCODE_BUTTON_Y -> if (first && g == null) does(Pet.Act.CUDDLE)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) { if (g != null) end(g) else if (row != Row.HOME) to(Row.HOME, when (row) { Row.FOOD -> 0; Row.DRESS -> 5; else -> 1 }.also { tried = null }) else dismiss() }
            else -> return false
        }
        return true
    }
    private fun way() = (if (right) 1 else 0) - if (left) 1 else 0

    private companion object { val COLOURS = intArrayOf(Color.rgb(255, 180, 60), Color.rgb(140, 225, 90), Color.rgb(90, 180, 250), Color.rgb(180, 130, 250)) }
}
