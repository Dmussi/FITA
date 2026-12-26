package app.mussi.fita.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Cappy, looked after. Left alone she only gets a little peckish or bored and
 * is glad to be visited: nothing bad ever happens to her, and there is always
 * something to give her for free.
 */
class Pet(var food: Float = 60f, var joy: Float = 60f, var rest: Float = 85f, var clean: Float = 70f, var coins: Int = 10, var love: Float = 0f,
          /** When the needs were last counted, in milliseconds. */
          var at: Long = 0, var asleep: Boolean = false,
          /** Seconds of play already turned into coins; -1 before the first visit. */
          var paid: Long = -1, var giftDay: Long = 0, var gameDay: Long = 0, var gameCoins: Int = 0,
          /** What hangs in her wardrobe, and what she wears. */
          val wardrobe: MutableSet<Outfit> = mutableSetOf(), var wears: Outfit? = null) {

    enum class Need(val label: String) { FOOD("Food"), JOY("Fun"), REST("Rest"), CLEAN("Bath") }
    /** The order of assets/pet.webp and assets/petitems.webp (tools/capy/pet.py). */
    enum class Pose { STAND, WAVE, MELON, DRINK, BATH, KICK, GAME, SLEEP, BALL, SUN, LOVED, HURRAY, THUMB, WONDER, HUG, SIT, TROPHY, JUMP, DANCE, PARTY, MEDAL, KING, MUSIC, WIZARD }
    /** Something to wear. The medal can't be bought: the club gives it. */
    enum class Outfit(val label: String, val pose: Pose, val price: Int) { PARTY("Party Hat", Pose.PARTY, 25), MUSIC("Headphones", Pose.MUSIC, 40), WIZARD("Wizard", Pose.WIZARD, 80), KING("Crown and Cape", Pose.KING, 150), MEDAL("Gold Medal", Pose.MEDAL, 0) }
    enum class Item { BOWL, PAD, SOAP, PILLOW, HEART, MELON, DRINK, POPCORN, BURGER, BALL, FOOTBALL, REDPAD, STAR, COIN, GIFT, MUSIC }

    /** Something to do with her: what it costs, what it gives, and from which level. */
    enum class Act(val label: String, val item: Item, val pose: Pose, val seconds: Float, val price: Int, val level: Int, val gives: Map<Need, Float>) {
        MELON("Watermelon", Item.MELON, Pose.MELON, 4f, 0, 1, mapOf(Need.FOOD to 25f)),
        DRINK("Drink", Item.DRINK, Pose.DRINK, 4f, 2, 1, mapOf(Need.FOOD to 15f, Need.JOY to 10f)),
        POPCORN("Popcorn", Item.POPCORN, Pose.HURRAY, 3f, 3, 2, mapOf(Need.FOOD to 25f, Need.JOY to 15f)),
        BURGER("Burger", Item.BURGER, Pose.THUMB, 3f, 5, 3, mapOf(Need.FOOD to 60f)),
        BALL("Beach Ball", Item.BALL, Pose.BALL, 4.5f, 0, 1, mapOf(Need.JOY to 25f, Need.REST to -8f)),
        FOOTBALL("Football", Item.FOOTBALL, Pose.KICK, 4.5f, 0, 2, mapOf(Need.JOY to 35f, Need.REST to -14f, Need.CLEAN to -10f)),
        VIDEO("Video Game", Item.REDPAD, Pose.GAME, 5f, 0, 3, mapOf(Need.JOY to 40f, Need.REST to -6f)),
        SUN("Sunbathe", Item.STAR, Pose.SUN, 5f, 0, 5, mapOf(Need.JOY to 25f, Need.REST to 25f)),
        BATH("Bath", Item.SOAP, Pose.BATH, 5f, 0, 1, mapOf(Need.CLEAN to 100f)),
        CUDDLE("Cuddle", Item.HEART, Pose.LOVED, 2.4f, 0, 1, mapOf(Need.JOY to 6f)),
    }

    fun of(n: Need) = when (n) { Need.FOOD -> food; Need.JOY -> joy; Need.REST -> rest; Need.CLEAN -> clean }
    private fun set(n: Need, v: Float) { val x = v.coerceIn(0f, 100f); when (n) { Need.FOOD -> food = x; Need.JOY -> joy = x; Need.REST -> rest = x; Need.CLEAN -> clean = x } }

    /** Time went by. However long it was, she is never worse than a little hungry. */
    fun pass(now: Long) {
        // A clock that was turned back is only believed from here on.
        val h = if (at <= 0) 0f else ((now - at) / 3_600_000f).coerceIn(0f, 240f); at = now
        fun less(n: Need, by: Float) { val v = of(n); set(n, if (v <= COSY) v else max(COSY, v - by)) }
        val slow = if (asleep) .4f else 1f
        less(Need.FOOD, h * 4f * slow); less(Need.JOY, h * 5f * slow); less(Need.CLEAN, h * 1.5f * slow)
        // She naps by herself when nobody is there.
        rest = min(100f, rest + h * if (asleep) 60f else 12f)
    }

    /** While you watch her sleep it goes faster. */
    fun doze(seconds: Float) { if (asleep) { rest = min(100f, rest + seconds * 2.5f); if (rest >= 100f) asleep = false } }

    val level: Int get() = 1 + floor(sqrt(love / STEP)).toInt()
    /** How far it is to the next level, 0 to 1. */
    val toward: Float get() { val a = level - 1; val from = a * a * STEP; val to = (a + 1) * (a + 1) * STEP; return ((love - from) / (to - from)).coerceIn(0f, 1f) }

    /** Why not now, or null. */
    fun refuses(a: Act): String? = when {
        asleep -> "Shh, she's sleeping."
        a.level > level -> "At level ${a.level}."
        a == Act.CUDDLE -> null
        a.price > coins -> "That costs ${a.price} coins. Play a game to earn some."
        Need.FOOD in a.gives && food > 95f -> "She's full. Maybe later."
        a == Act.BATH && clean > 95f -> "She's squeaky clean already."
        (a.gives[Need.REST] ?: 0f) < 0 && rest < 15f -> "She's too sleepy for that."
        else -> null
    }

    /** Pays for it and puts it on. False when there aren't enough coins, or it isn't for sale. */
    fun buy(o: Outfit): Boolean { if (o in wardrobe || o.price == 0 || coins < o.price) return false; coins -= o.price; wardrobe += o; wears = o; return true }

    /** Does it. True when she reached another level. */
    fun give(a: Act): Boolean {
        val before = level
        coins -= a.price
        care(a.gives); return level > before
    }

    /** What she needed counts, so doing one thing over and over doesn't. */
    private fun care(all: Map<Need, Float>) {
        var good = 0f
        for ((n, by) in all) { val was = of(n); set(n, was + by); good += max(0f, of(n) - was) }
        love += good / 4f
    }

    /** Coins for what was played since: one for five minutes. Gives how many. */
    fun earn(played: Long): Int {
        // Playing before she moved in is worth something too.
        if (paid < 0) { paid = max(0, played - WELCOME * WORTH) }
        if (played < paid) { paid = played; return 0 }
        val n = ((played - paid) / WORTH).toInt()
        paid += n * WORTH; coins += n; return n
    }

    /** A little present once a day. 0: it was opened. */
    fun gift(day: Long): Int { if (day == giftDay) return 0; giftDay = day; coins += GIFT; return GIFT }

    /** After catching treats: fun for her, and some coins, not without end. Coins, and whether she reached another level. */
    fun caught(score: Int, day: Long): Pair<Int, Boolean> {
        val before = level
        if (day != gameDay) { gameDay = day; gameCoins = 0 }
        val n = min(score / 5, MOST - gameCoins).coerceIn(0, 6)
        gameCoins += n; coins += n
        care(mapOf(Need.JOY to min(45f, 15f + score), Need.REST to -10f))
        return n to (level > before)
    }

    /** What is on her mind. */
    fun words(): String = if (asleep) "Cappy is dreaming of melons." else when (Need.entries.minByOrNull { of(it) }!!.takeIf { of(it) < 50f }) {
        Need.FOOD -> "Cappy could eat something."; Need.JOY -> "Cappy wants to play."; Need.REST -> "Cappy is getting sleepy."; Need.CLEAN -> "Cappy would love a bath."
        null -> if (Need.entries.all { of(it) > 85f }) "Cappy couldn't be happier." else "Cappy is glad you're here."
    }
    /** How she stands about when nothing is going on. */
    fun mood(): Pose = if (asleep) Pose.SLEEP else if (food < 50f) Pose.WONDER else if (wears != null) wears!!.pose else if (Need.entries.all { of(it) > 85f }) Pose.HUG else Pose.STAND

    companion object {
        /** She is never worse than this for being left alone. */
        const val COSY = 40f
        const val WORTH = 300L
        private const val WELCOME = 20L
        const val GIFT = 5
        private const val MOST = 12
        private const val STEP = 25f
    }
}

/** Catching treats: they fall, she runs under them. Everything in screens wide and high. */
class Catch(private val chance: kotlin.random.Random = kotlin.random.Random.Default) {
    class Falls(val item: Pet.Item, val x: Float, var y: Float, val speed: Float, val spin: Float) { var turn = 0f }
    val falling = ArrayList<Falls>()
    var x = .5f; private set
    var left = LENGTH; private set
    var score = 0; private set
    /** Which way she runs: -1, 0 or 1. */
    var way = 0
    /** Where a finger is, or null. */
    var goal: Float? = null
    var facing = 1f; private set
    val running: Boolean get() = way != 0 || goal?.let { kotlin.math.abs(it - x) > .012f } == true
    private var next = .4f
    val over get() = left <= 0f

    /** Gives back what was caught just now. */
    fun step(seconds: Float): List<Falls> {
        val dt = seconds.coerceIn(0f, .05f)
        if (over) return emptyList()
        left -= dt
        val by = .62f * dt; val g = goal
        val go = if (way != 0) way * by else if (g != null) (g - x).coerceIn(-by * 1.5f, by * 1.5f) else 0f
        if (go > .0005f) facing = 1f else if (go < -.0005f) facing = -1f
        x = (x + go).coerceIn(.07f, .93f)
        next -= dt
        if (next <= 0 && left > 1.2f) {
            val faster = 1f - left / LENGTH
            next = .85f - .4f * faster + chance.nextFloat() * .25f
            val item = TREATS[chance.nextInt(TREATS.size)]
            falling += Falls(item, .1f + chance.nextFloat() * .8f, -.1f, .34f + .24f * faster + chance.nextFloat() * .1f, (chance.nextFloat() - .5f) * 160f)
        }
        val got = ArrayList<Falls>()
        for (f in falling) { f.y += f.speed * dt; f.turn += f.spin * dt; if (f.y in MOUTH..MOUTH + .16f && kotlin.math.abs(f.x - x) < .075f) got += f }
        falling.removeAll(got.toSet()); falling.removeAll { it.y > 1.15f }
        for (f in got) score += points(f.item)
        return got
    }

    companion object {
        const val LENGTH = 30f
        /** How high up her mouth is. */
        const val MOUTH = .60f
        private val TREATS = arrayOf(Pet.Item.MELON, Pet.Item.MELON, Pet.Item.MELON, Pet.Item.POPCORN, Pet.Item.DRINK, Pet.Item.STAR)
        fun points(i: Pet.Item) = if (i == Pet.Item.STAR) 3 else 1
    }
}
