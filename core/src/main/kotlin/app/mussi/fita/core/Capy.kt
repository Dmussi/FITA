package app.mussi.fita.core

import kotlin.math.*
import kotlin.random.Random

/**
 * The capybara who lives on the shelf. It stands on the wood at the shelf's
 * edge, wanders between the two sides, jumps when a box opens, gives a thumbs
 * up when a game goes in, and plays or sleeps when nobody is about.
 *
 * It keeps to the sides: the middle belongs to the console or the game there.
 */
class Capy(private val chance: Random = Random.Default) {
    enum class Doing { STANDING, WALKING, RUNNING, JUMPING, CHEERING, SHOWING, WAVING, LOVING, HURRAY, KICKING, PLAYING, SLEEPING }

    var doing = Doing.STANDING; private set
    /** Where it stands, and which way it looks: 1 is right. */
    var x = 0f; private set
    private var facing = 1f
    private var goal = 0f
    /** Seconds since it began what it is doing, and how long that is to last. */
    private var time = 0f
    private var lasts = 3f
    /** Seconds since anyone pressed anything. */
    private var alone = 0f
    private var edge = 2.3f
    private var placed = false
    /** What it does once it gets where it is going. */
    private var then = Doing.STANDING

    /** It is late: she sleeps instead of playing. */
    var late = false
    /** What she passes the time with: a cell of the last row, or her controller. */
    private var pastime = 0
    private val resting get() = doing == Doing.PLAYING || doing == Doing.SLEEPING

    /** It is up to something. Resting or standing, the screen may rest too. */
    val busy get() = doing != Doing.STANDING && !resting || alone < NAP + 2f

    /** How far out it can go on a screen of this shape and still be seen whole. */
    fun fit(aspect: Float) {
        edge = SIGHT * aspect - TALL * .45f
        if (!placed) { placed = true; x = -edge - 1f; run(side(-1f), Doing.WAVING) }
        if (abs(x) > edge && doing != Doing.RUNNING) x = x.coerceIn(-edge, edge)
        goal = goal.coerceIn(-edge, edge)
    }

    /** Someone pressed something: it gets up. */
    fun stir() {
        alone = 0f
        if (resting) begin(Doing.STANDING, 1.5f)
    }

    /** A box opens, or it was tapped. */
    fun jump() { stir(); if (doing != Doing.RUNNING) begin(Doing.JUMPING, HOP) }
    fun cheer() { stir(); begin(Doing.CHEERING, 2.6f) }
    fun wave() { stir(); begin(Doing.WAVING, 2.2f) }

    /** A game became a favorite. */
    fun love() { stir(); begin(Doing.LOVING, 2.6f) }

    /** Tapped: petted, mostly. */
    fun poke() { stir(); when (chance.nextInt(6)) { 0 -> begin(Doing.SHOWING, 2.6f); 3 -> begin(Doing.KICKING, 1.8f); 1 -> begin(Doing.HURRAY, 1.8f); 2 -> begin(Doing.JUMPING, HOP); else -> love() } }

    /** Another set of games slides in: it runs to the other side. */
    fun cross() { stir(); run(side(if (x > 0) -1f else 1f), Doing.STANDING) }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .05f)
        time += dt; alone += dt
        when (doing) {
            Doing.WALKING, Doing.RUNNING -> {
                val by = (if (doing == Doing.RUNNING) RUNS else WALKS) * dt
                if (abs(goal - x) <= by) {
                    x = goal
                    // It turns to the middle, where the games are.
                    facing = if (x > 0) -1f else 1f
                    begin(then, if (then == Doing.WAVING) 2.2f else rest())
                } else x += sign(goal - x) * by
            }
            Doing.PLAYING, Doing.SLEEPING -> {}
            Doing.STANDING -> if (alone > NAP) { pastime = PASTIMES[chance.nextInt(PASTIMES.size)]; begin(if (late) Doing.SLEEPING else Doing.PLAYING, 0f) } else if (time > lasts) next()
            else -> if (time > lasts) begin(Doing.STANDING, rest())
        }
    }

    private fun rest() = 3f + chance.nextFloat() * 4f

    private fun next() {
        when (chance.nextInt(6)) {
            0 -> begin(Doing.WAVING, 2.2f)
            1 -> begin(Doing.SHOWING, 3f)
            // Now and then all the way across, quickly: it passes the middle.
            2 -> run(side(if (x > 0) -1f else 1f), Doing.STANDING)
            else -> walk(side(if (x > 0) 1f else -1f))
        }
    }

    private fun side(which: Float) = which * mix(min(NEAR, edge), edge, chance.nextFloat())

    private fun walk(to: Float) { go(to, Doing.WALKING, Doing.STANDING) }
    private fun run(to: Float, after: Doing) { go(to, Doing.RUNNING, after) }
    private fun go(to: Float, how: Doing, after: Doing) {
        goal = to; then = after
        facing = if (to >= x) 1f else -1f
        begin(how, 0f)
    }

    private fun begin(what: Doing, seconds: Float) { doing = what; time = 0f; lasts = seconds }

    /** How far off the wood it is. */
    private val lift get() = when (doing) {
        Doing.JUMPING -> { val t = ((time - .16f) / (HOP - .32f)).coerceIn(0f, 1f); 4 * t * (1 - t) * TALL * .62f }
        Doing.KICKING -> abs(sin(time * 6f)) * TALL * .10f
        Doing.HURRAY -> abs(sin(time * 7f)) * TALL * .22f
        else -> 0f
    }

    /** Its cell in the picture: row and column. */
    private fun cell(): Pair<Int, Int> = when (doing) {
        // Eyes open, a slow smile, open again.
        Doing.STANDING -> 0 to if (time % 4.2f < 2.4f) 6 + (time * 1.6f).toInt() % 2 else ((time * 3.2f).toInt() % 6)
        Doing.WALKING -> walkFrame(time * WALKS / TALL).let { i -> Pair(1 + i / COLUMNS, i % COLUMNS) }
        Doing.RUNNING -> 7 to runFrame(time)
        Doing.JUMPING -> 3 to (time / HOP * 6f).toInt().coerceIn(0, 5)
        Doing.WAVING -> 4 to 2
        Doing.PLAYING -> if (pastime < 0) 5 to 0 else 6 to pastime
        Doing.SLEEPING -> 6 to 5
        Doing.KICKING -> 6 to 3
        Doing.LOVING -> 5 to 2
        Doing.HURRAY -> 5 to 3
        Doing.CHEERING -> 5 to 4
        Doing.SHOWING -> 5 to 5
    }

    /** Its shadow, then itself, then what floats over it. */
    fun draws(light: Float = 1f): List<Draw> {
        val (row, col) = cell()
        val up = lift
        // A breath, and a rock from side to side while it waves or cheers.
        val breath = if (doing == Doing.WALKING || doing == Doing.RUNNING || doing == Doing.JUMPING) 0f else sin(alone * 2.6f) * .010f
        val rock = when (doing) { Doing.WAVING -> sin(time * 9f) * 3.2f; Doing.CHEERING, Doing.SHOWING, Doing.LOVING -> sin(time * 7f) * 2f; else -> 0f }
        // Its cartridge and its Zs have letters, which never read backwards.
        val look = if (doing == Doing.SHOWING || cell().let { it.first == 6 && it.second == 5 }) 1f else facing
        val size = TALL * CELL / STANDING
        val foot = size * (CELL - FEET) / CELL
        val under = 1f - up / TALL * .5f
        val shade = Draw(cells[4 * COLUMNS + 7], Mat4.move(x, .004f, Z) * Mat4.scale(TALL * 1.05f * under, 1f, TALL * .62f) * Mat4.rotX(-90f) * Mat4.move(0f, -.5f, 0f), -2, under, 1f)
        val self = Draw(cells[row * COLUMNS + col], Mat4.move(x, up + .006f, Z) * Mat4.rotZ(rock) * Mat4.scale(size * look, size * (1f + breath), 1f) * Mat4.move(0f, -foot / size, 0f), -2, 1f, light)
        val over = when (doing) { Doing.LOVING -> 6; Doing.SLEEPING -> return listOf(shade, self); else -> return listOf(shade, self) }
        // A heart rises and fades; sleep only sways.
        val t = if (over == 6) (time / 1.3f) % 1f else 0f
        val (ox, oy) = if (over == 6) .13f to 1.02f + t * .30f else .20f to .84f + sin(alone * 1.6f) * .03f
        val big = size * if (over == 6) .82f + t * .2f else 1f
        val seen = if (over == 6) min(1f, t * 6f) * (1f - ease(t, .55f, 1f)) else 1f
        return listOf(shade, self, Draw(cells[5 * COLUMNS + over], Mat4.move(x + ox * TALL * look, up + oy * TALL, Z + .01f) * Mat4.scale(big, big, 1f) * Mat4.move(0f, -.5f, 0f), -2, seen, light))
    }

    /** The middle of it, to find it under a finger. */
    fun middle() = floatArrayOf(x, TALL / 2 + lift, Z)

    companion object {
        const val COLUMNS = 8
        const val ROWS = 8
        const val TALL = .46f
        private const val Z = .80f
        /** Half the width in sight at Z, on a square screen. */
        private const val SIGHT = 1.32f
        /** Nearer the middle than this it would stand in front of the game. */
        private const val NEAR = 1.45f
        private const val HOP = .85f
        private const val NAP = 24f
        /** Melon, a drink, a bath, a game, a ball, the sun; -1 is her controller. By day even a nap. */
        private val PASTIMES = intArrayOf(0, 1, 2, 4, 5, 6, 7, -1)
        // The picture's measures (tools/capy/prepare.py).
        private const val CELL = 224f
        private const val FEET = 208f
        private const val STANDING = 196f
        // Her steps (tools/capy/steps.py): a full turn of her legs, sixteen frames walking and eight running.
        const val WALK = 16
        const val RUN = 8
        /** How far one full turn takes her, in her own heights: so a foot on the ground stays where it is. */
        private const val TURN = .416f
        /** The walk's frame after [way], in her heights. */
        fun walkFrame(way: Float) = (way / TURN * WALK).toInt() % WALK
        /** The run's frame at [t] seconds. */
        fun runFrame(t: Float) = (t * 22f).toInt() % RUN
        // assets/steps.webp has them larger: the walk's two rows, the run's, and standing.
        const val STEPS_ROWS = 4
        const val STAND = 24
        /** Where the ground is in one of its cells, and how much of a cell she is high. */
        const val STEPS_FEET = 300f / 320f
        const val STEPS_TALL = 280f / 320f
        private const val WALKS = .32f
        private const val RUNS = 2.2f

        /** A sheet one high for each cell, standing on its lower edge. */
        val cells: List<Part> = List(ROWS * COLUMNS) {
            val r = it / COLUMNS; val c = it % COLUMNS
            // A hair inside the cell, so its neighbours never show.
            val e = 1f / CELL
            Part(Shaper().sheet(listOf(P(.5f, 1f), P(-.5f, 1f), P(-.5f, 0f), P(.5f, 0f)), 0f)
                .window((c + e) / COLUMNS, (r + e) / ROWS, (c + 1 - e) / COLUMNS, (r + 1 - e) / ROWS).mesh(), Surface.PHOTO, 0xFFFFFF, Picture.FRONT)
        }
    }
}
