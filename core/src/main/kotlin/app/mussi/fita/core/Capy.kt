package app.mussi.fita.core

import kotlin.math.*
import kotlin.random.Random

/**
 * The capybara who lives on the shelf. It stands on the wood at the shelf's
 * edge, wanders between the two sides, jumps when a box opens, gives a thumbs
 * up when a game goes in, and sits down to play when nobody is about.
 *
 * It keeps to the sides: the middle belongs to the console or the game there.
 */
class Capy(private val chance: Random = Random.Default) {
    enum class Doing { STANDING, WALKING, RUNNING, JUMPING, CHEERING, SHOWING, WAVING, SITTING }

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

    /** It is up to something. Sitting or standing, the screen may rest. */
    val busy get() = doing != Doing.STANDING && doing != Doing.SITTING || alone < NAP + 2f

    /** How far out it can go on a screen of this shape and still be seen whole. */
    fun fit(aspect: Float) {
        edge = SIGHT * aspect - TALL * .45f
        if (!placed) { placed = true; x = -edge - 1f; run(side(-1f), Doing.WAVING) }
        if (abs(x) > edge && doing != Doing.RUNNING) x = x.coerceIn(-edge, edge)
        goal = goal.coerceIn(-edge, edge)
    }

    /** Someone pressed something: it gets up if it was sitting. */
    fun stir() {
        alone = 0f
        if (doing == Doing.SITTING) begin(Doing.STANDING, 1.5f)
    }

    /** A box opens, or it was tapped. */
    fun jump() { stir(); if (doing != Doing.RUNNING) begin(Doing.JUMPING, HOP) }
    fun cheer() { stir(); begin(Doing.CHEERING, 2.6f) }
    fun wave() { stir(); begin(Doing.WAVING, 2.2f) }

    /** Tapped: a jump, or one of the things it does to say hello. */
    fun poke() { stir(); when (chance.nextInt(4)) { 0 -> begin(Doing.SHOWING, 2.6f); 1 -> cheer(); 2 -> wave(); else -> begin(Doing.JUMPING, HOP) } }

    /** Another set of games slides in: it runs to the other side. */
    fun cross() { stir(); run(side(if (x > 0) -1f else 1f), Doing.STANDING) }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .05f)
        time += dt; alone += dt
        when (doing) {
            Doing.WALKING, Doing.RUNNING -> {
                val by = (if (doing == Doing.RUNNING) 2.6f else .62f) * dt
                if (abs(goal - x) <= by) {
                    x = goal
                    // It turns to the middle, where the games are.
                    facing = if (x > 0) -1f else 1f
                    begin(then, if (then == Doing.WAVING) 2.2f else rest())
                } else x += sign(goal - x) * by
            }
            Doing.SITTING -> {}
            Doing.STANDING -> if (alone > NAP) begin(Doing.SITTING, 0f) else if (time > lasts) next()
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
    private val lift get() = if (doing == Doing.JUMPING) { val t = ((time - .16f) / (HOP - .32f)).coerceIn(0f, 1f); 4 * t * (1 - t) * TALL * .62f } else 0f

    /** Its cell in the picture: row and column. */
    private fun cell(): Pair<Int, Int> = when (doing) {
        // Eyes open, a slow smile, open again.
        Doing.STANDING -> 0 to if (time % 4.2f < 2.4f) 6 + (time * 1.6f).toInt() % 2 else ((time * 3.2f).toInt() % 6)
        Doing.WALKING -> 1 to STRIDE[(time * 9f).toInt() % STRIDE.size]
        Doing.RUNNING -> 2 to (time * 15f).toInt() % 8
        Doing.JUMPING -> 3 to (time / HOP * 6f).toInt().coerceIn(0, 5)
        Doing.CHEERING -> 4 to 0
        Doing.SHOWING -> 4 to 1
        Doing.WAVING -> 4 to 2
        Doing.SITTING -> 4 to 3
    }

    /** Its shadow, then itself. */
    fun draws(light: Float = 1f): List<Draw> {
        val (row, col) = cell()
        val up = lift
        // A breath, and a rock from side to side while it waves or cheers.
        val breath = if (doing == Doing.WALKING || doing == Doing.RUNNING || doing == Doing.JUMPING) 0f else sin(alone * 2.6f) * .010f
        val rock = when (doing) { Doing.WAVING -> sin(time * 9f) * 3.2f; Doing.CHEERING, Doing.SHOWING -> sin(time * 7f) * 2f; else -> 0f }
        // Its cartridge has words on it, which never read backwards.
        val look = if (doing == Doing.SHOWING) 1f else facing
        val size = TALL * CELL / STANDING * if (doing == Doing.SITTING) .84f else 1f
        val foot = size * (CELL - FEET) / CELL
        val under = 1f - up / TALL * .5f
        val shade = Draw(cells[4 * COLUMNS + 7], Mat4.move(x, .004f, Z) * Mat4.scale(TALL * 1.05f * under, 1f, TALL * .62f) * Mat4.rotX(-90f) * Mat4.move(0f, -.5f, 0f), -2, under, 1f)
        val self = Draw(cells[row * COLUMNS + col], Mat4.move(x, up + .006f, Z) * Mat4.rotZ(rock) * Mat4.scale(size * look, size * (1f + breath), 1f) * Mat4.move(0f, -foot / size, 0f), -2, 1f, light)
        return listOf(shade, self)
    }

    /** The middle of it, to find it under a finger. */
    fun middle() = floatArrayOf(x, TALL / 2 + lift, Z)

    companion object {
        const val COLUMNS = 8
        const val ROWS = 5
        const val TALL = .46f
        private const val Z = .80f
        /** Half the width in sight at Z, on a square screen. */
        private const val SIGHT = 1.32f
        /** Nearer the middle than this it would stand in front of the game. */
        private const val NEAR = 1.45f
        private const val HOP = .85f
        private const val NAP = 24f
        // The picture's measures (tools/capy/prepare.py).
        private const val CELL = 224f
        private const val FEET = 208f
        private const val STANDING = 196f
        /** The walk's frames in the order one leg passes the other. */
        private val STRIDE = intArrayOf(3, 4, 2, 6, 5, 6, 2, 4)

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
