package app.mussi.fita.core

import kotlin.math.abs
import kotlin.random.Random

/**
 * Cappy on the second screen while a game is on: she comes in, waves, and then
 * passes the time her own way, mostly with a game of hers. She is company and
 * no distraction: she stays with a thing for a while, and says little.
 */
class Company(private val title: String, /** What she stands about in, or null. */ private val dress: Pet.Pose? = null, private val chance: Random = Random.Default) {
    /** How long she stays with it in seconds, and how often she picks it. */
    private class Pastime(val pose: Pet.Pose, val from: Float, val to: Float, val often: Int)

    /** Across the screen, 0 to 1, and which way she looks: 1 is right. */
    var x = -.25f; private set
    var facing = 1f; private set
    /** What she does, or null on her way somewhere. */
    var pose: Pet.Pose? = null; private set
    var running = false; private set
    /** Seconds since that began. */
    var time = 0f; private set
    /** It is late: she is sleepy. */
    var late = false
    /** What she says, or null. */
    var says: String? = null; private set
    private var said = 0f
    /** How far she has come on her way, in screens. */
    var way = 0f; private set
    private var goal = .32f
    private var then = Pet.Pose.WAVE
    private var lasts = 0f
    private var last: Pet.Pose? = null
    private var halves = 0
    /** Seconds the game has been on. */
    var played = 0f; private set

    val asleep get() = pose == Pet.Pose.SLEEP

    /** Seconds until something moves enough to be drawn again. */
    val pace: Float get() = when (pose) { null, Pet.Pose.KICK, Pet.Pose.HURRAY, Pet.Pose.TROPHY, Pet.Pose.JUMP, Pet.Pose.DANCE, Pet.Pose.LOVED, Pet.Pose.WAVE -> 1f / 30; Pet.Pose.SLEEP -> 1f / 8; else -> if (time < .5f) 1f / 30 else 1f / 12 }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .5f)
        time += dt; played += dt
        if (says != null) { said -= dt; if (said <= 0f) says = null }
        val half = (played / 1800f).toInt()
        if (half > halves) { halves = half; say(words(half)) }
        if (pose == null) {
            val by = (if (running) .55f else .22f) * dt; way += by
            if (abs(goal - x) <= by) { x = goal; if (then == Pet.Pose.WAVE && last == null) say("$title! Have fun!"); begin(then) } else x += if (goal > x) by else -by
        } else if (time > lasts) next()
    }

    /** How often there was something to celebrate: stars go up each time. */
    var cheers = 0; private set
    /** The player did something great. She drops whatever she is doing. */
    fun cheer(what: String) { x = x.coerceIn(.14f, .86f); begin(CHEERS[cheers % CHEERS.size]); lasts = 5f; say(what); cheers++ }

    private fun words(half: Int): String = when {
        late -> "It's late. One more level, then bed?"
        half == 1 -> "Half an hour already! Going well?"
        half == 2 -> "One hour! Give your paws a stretch."
        half % 2 == 0 -> "${half / 2} hours! How about a little break?"
        else -> "I like watching you play."
    }
    private fun say(what: String) { says = what; said = 6f }

    private fun next() {
        // A nap is only over when it's over.
        val all = PASTIMES.filter { it.pose != last }.map { it to if (it.pose == Pet.Pose.SLEEP) (if (late) 14 else if (played > 2400f) 2 else 0) else it.often }
        var n = chance.nextInt(all.sumOf { it.second })
        val p = all.first { n -= it.second; n < 0 }.first.pose
        // Often she looks for another place first.
        if (chance.nextInt(3) > 0) go(.2f + chance.nextFloat() * .6f, false, p) else begin(p)
    }

    private fun go(to: Float, run: Boolean, after: Pet.Pose) {
        goal = to.coerceIn(.14f, .86f); then = after; running = run
        if (abs(goal - x) < .04f) { begin(after); return }
        facing = if (goal > x) 1f else -1f
        pose = null; time = 0f; way = 0f
    }

    private fun begin(p: Pet.Pose) {
        pose = if (dress != null && (p == Pet.Pose.STAND || p == Pet.Pose.SIT)) dress else p; time = 0f; running = false; last = p
        val t = PASTIMES.firstOrNull { it.pose == p }
        lasts = if (t == null) 2.6f else t.from + chance.nextFloat() * (t.to - t.from)
        // She faces the middle.
        facing = if (x > .5f) -1f else 1f
    }

    /** A finger at [at]. True when it was on her, and she is petted. [near] is half of how wide she is. */
    fun touch(at: Float, near: Float): Boolean {
        if (abs(at - x) < near) { if (pose != Pet.Pose.LOVED) begin(if (chance.nextInt(5) == 0) Pet.Pose.HUG else Pet.Pose.LOVED) else time = .4f; return true }
        go(at, true, listOf(Pet.Pose.WAVE, Pet.Pose.THUMB, Pet.Pose.HURRAY)[chance.nextInt(3)])
        return false
    }

    private companion object {
        val CHEERS = arrayOf(Pet.Pose.TROPHY, Pet.Pose.DANCE, Pet.Pose.JUMP, Pet.Pose.HURRAY)
        val PASTIMES = listOf(
            Pastime(Pet.Pose.GAME, 30f, 70f, 7), Pastime(Pet.Pose.SIT, 12f, 25f, 3), Pastime(Pet.Pose.STAND, 6f, 12f, 2), Pastime(Pet.Pose.MELON, 15f, 25f, 2), Pastime(Pet.Pose.DRINK, 12f, 22f, 2),
            Pastime(Pet.Pose.BALL, 12f, 20f, 1), Pastime(Pet.Pose.KICK, 5f, 8f, 1), Pastime(Pet.Pose.SUN, 25f, 45f, 1), Pastime(Pet.Pose.BATH, 20f, 35f, 1), Pastime(Pet.Pose.WONDER, 6f, 10f, 1), Pastime(Pet.Pose.SLEEP, 90f, 180f, 0),
        )
    }
}
