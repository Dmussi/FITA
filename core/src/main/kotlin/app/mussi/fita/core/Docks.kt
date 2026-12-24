package app.mussi.fita.core

import kotlin.math.*

/** Some draws that belong together: solid things hide each other, flat ones lie in their order. */
class Layer(val deep: Boolean, val draws: List<Draw>)

/**
 * How a game goes into the picture of its console. Everything is measured on
 * that picture (assets/consoles), in its own pixels, so a real cartridge or
 * disc lines up with what is painted there.
 */
class Dock(
    val w: Float, val h: Float,
    /** The middle of the opening. */
    val at: P,
    /** Across a cartridge, up it, and through it towards you: what each looks like on the picture. */
    val across: P, val up: P, val through: P,
    /** How much of it goes in. */
    val sinks: Float,
    /** The opening, dark once the flap gives way. Empty: it goes in behind the console. */
    val hole: List<P> = emptyList(),
    /** The near side of the opening, drawn again over the game. */
    val lip: List<P> = emptyList(),
    /** A round lid: from its middle to its right edge, and to its back edge. */
    val lid: Pair<P, P>? = null,
    /** A handheld's screen: its corners from the upper left, clockwise. */
    val screen: List<P> = emptyList(),
)

object Docks {
    private val all = mapOf(
        "snes" to Dock(806f, 454f, P(384f, 97f), P(346f, -37f), P(0f, -196f), P(37f, 41f), .40f,
            hole = listOf(P(191f, 95f), P(538f, 57f), P(582f, 101f), P(221f, 141f)),
            lip = listOf(P(0f, 166f), P(221f, 141f), P(582f, 101f), P(806f, 76f), P(806f, 454f), P(0f, 454f))),
        "gba" to Dock(806f, 524f, P(384f, 58f), P(330f, -32f), P(-8f, -196f), P(14f, 30f), .62f,
            screen = listOf(P(277f, 146f), P(566f, 105f), P(574f, 309f), P(284f, 355f))),
        "psx" to Dock(806f, 506f, P(405f, 171f), P(198f, -32f), P(0f, -152f), P(-38f, -129f), 0f, lid = P(198f, -32f) to P(-38f, -129f)),
    )
    operator fun get(id: String): Dock? = all[id]

    // ---- The way in, in seconds ----------------------------------------------

    const val COMES = .55f; const val DROPS = .50f; const val IN = .98f
    /** A disc lies down sooner: its lid has to shut. */
    const val LIES = .92f; const val SHUTS = 1.28f
    /** The view goes to the screen, the screen comes on, the game fills it. */
    const val LOOKS = 1.35f; const val LIT = 1.62f; const val FILLS = 2.35f; const val ALL = 2.75f

    private const val PLACE = .66f; private const val SINK = -.15f

    /** From the picture's pixels to the shelf. */
    private class Plane(val d: Dock, val x: Float) {
        val tall = min(1.48f, 2.30f * d.h / d.w); val k = tall / d.h
        fun x(p: P) = x + (p.x - d.w / 2) * k
        fun y(p: P) = SINK + (d.h - p.y) * k
        /** Its columns are how one unit along x, y and z looks. [out] keeps nearer things nearer. */
        fun matrix(at: P, ex: P, ey: P, ez: P, out: Float, z: Float = PLACE): Mat4 = Mat4(floatArrayOf(ex.x * k, -ex.y * k, 0f, 0f, ey.x * k, -ey.y * k, 0f, 0f, ez.x * k, -ez.y * k, out, 0f, x(at), y(at), z, 1f))
        fun flat() = Mat4.move(x - d.w * k / 2, SINK, PLACE) * Mat4.scale(k)
    }

    private val sheets = java.util.concurrent.ConcurrentHashMap<String, Part>()
    /** A piece of the picture, or a shape on it, in the picture's own pixels with y up. */
    private fun cut(key: String, d: Dock, shape: List<P>, surface: Surface, colour: Int, picture: Picture): Part = sheets.getOrPut(key) {
        val o = shape.map { P(it.x, d.h - it.y) }.let { p -> if (area(p) < 0) p.reversed() else p }
        val s = Shaper().sheet(o, 0f)
        if (picture == Picture.CONSOLE) s.window(o.minOf { it.x } / d.w, 1 - o.maxOf { it.y } / d.h, o.maxOf { it.x } / d.w, 1 - o.minOf { it.y } / d.h)
        Part(s.mesh(), surface, colour, picture)
    }
    private fun area(p: List<P>) = p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; (a.x * b.y - b.x * a.y).toDouble() }

    private fun P.times(k: Float) = P(x * k, y * k)
    private fun P.plus(o: P) = P(x + o.x, y + o.y)

    class Scene(val layers: List<Layer>, val shades: List<Shade>, /** The middle of a handheld's screen on the shelf, and how wide it is. */ val screen: FloatArray?)

    /** [t] seconds in; [held] is the game as it hangs in the air at 0. */
    fun scene(id: String, d: Dock, media: MediaModel, game: Int, held: Mat4, t: Float, clock: Float): Scene {
        val come = ease(t, 0f, COMES)
        // It gives a little when the game clicks home.
        val knock = if (t in IN..IN + .22f) sin((t - IN) / .22f * PI.toFloat()) * .018f else 0f
        val p = Plane(d, 4.6f * (1 - come)); val dip = Mat4.move(0f, -knock, 0f)
        val whole = listOf(P(0f, 0f), P(d.w, 0f), P(d.w, d.h), P(0f, d.h))
        val photo = Draw(cut("$id:all", d, whole, Surface.PHOTO, 0xFFFFFF, Picture.CONSOLE), dip * p.flat(), game, 1f, 1.04f)
        val layers = ArrayList<Layer>()

        // Where the game is: from your hand to over the console, then in.
        fun blend(a: Mat4, b: Mat4, k: Float) = Mat4(FloatArray(16) { mix(a.m[it], b.m[it], k) })
        val over = ease(t, .05f, COMES + .05f)
        if (d.lid == null) {
            val push = ease(t, COMES + .02f, IN).let { it * it * (1.15f - .15f * it) }
            val high = mix(1.02f, .5f - d.sinks, push)
            val ex = d.across.times(1 / media.width); val ey = d.up.times(1 / media.height); val ez = d.through.times(1 / media.depth)
            // Its lower edge starts over the opening's middle.
            val there = p.matrix(d.at.plus(d.up.times(high)), ex, ey, ez, .22f / media.depth, PLACE + .10f)
            val cart = Layer(true, media.parts.map { Draw(it, dip * blend(held, there, over), game, 1f, 1f) })
            if (d.hole.isEmpty()) { layers += cart; layers += Layer(false, listOf(photo)) }
            else {
                val open = ease(t, COMES - .12f, COMES + .22f)
                layers += Layer(false, listOf(photo, Draw(cut("$id:hole", d, d.hole, Surface.INNER, 0x6A6872, Picture.NONE), dip * p.flat(), game, open, .75f)))
                layers += cart
                // In the air it is in front of everything; going in, the near side hides it.
                if (t > COMES) layers += Layer(false, listOf(Draw(cut("$id:lip", d, d.lip, Surface.PHOTO, 0xFFFFFF, Picture.CONSOLE), dip * p.flat(), game, 1f, 1.04f)))
            }
        } else {
            val (right, back) = d.lid
            val lift = ease(t, .18f, COMES + .05f) * (1 - ease(t, LIES + .04f, SHUTS))
            val turn = lift * 100f * PI.toFloat() / 180f
            // Flat on the console: x to its right, y to its back, z up out of it.
            val well = p.matrix(d.at, right, back, d.up, .34f, PLACE + .02f)
            val down = ease(t, COMES - .02f, LIES)
            val ry = .60f / .67f / (media.width / 2)
            val lying = p.matrix(d.at.plus(d.up.times(mix(.95f, -.055f, down))), right.times(ry), back.times(ry), d.up.times(ry), .34f, PLACE + .06f)
            val solid = ArrayList<Draw>()
            if (lift > .002f) {
                for (part in wells) solid += Draw(part, dip * well, game, 1f, .9f)
                val spin = Mat4.rotZ(-(t * 220f + max(0f, t - LIES) * 500f))
                for (part in media.parts) solid += Draw(part, dip * blend(held, lying * spin, over), game, 1f, 1f)
                // The lid is the painted one, lifted off the picture, and turns on its back edge.
                val c = cos(turn); val s = sin(turn)
                val y = P(back.x * c + d.up.x * s, back.y * c + d.up.y * s); val z = P(d.up.x * c - back.x * s, d.up.y * c - back.y * s)
                val hinge = d.at.plus(back)
                val lid = p.matrix(hinge.plus(y.times(-1f)), right, y, z, .34f * c + .02f, PLACE + .10f - .10f * s)
                solid += Draw(lidTop(id, d, right, back), dip * lid, game, 1f, 1.04f)
                for (part in lidUnder) solid += Draw(part, dip * lid, game, 1f, .95f)
                layers += Layer(false, listOf(photo)); layers += Layer(true, solid)
            } else {
                layers += Layer(false, listOf(photo))
                if (t < SHUTS) layers += Layer(true, media.parts.map { Draw(it, blend(held, lying, over), game, 1f, 1f) })
            }
        }

        var screen: FloatArray? = null
        if (d.screen.isNotEmpty()) {
            val mid = P(d.screen.sumOf { it.x.toDouble() }.toFloat() / 4, d.screen.sumOf { it.y.toDouble() }.toFloat() / 4)
            screen = floatArrayOf(p.x(mid), p.y(mid) - knock, PLACE, hypot(d.screen[1].x - d.screen[0].x, d.screen[1].y - d.screen[0].y) * p.k)
            val on = ease(t, IN + .10f, IN + .34f)
            if (on > 0f) layers += Layer(false, listOf(Draw(lit(id, d), dip * p.flat(), game, on, 1f)))
        }
        return Scene(layers, listOf(), screen)
    }

    /** What is under the lid: a dark well, a rim, the spindle. One unit is the lid's radius. */
    private val wells: List<Part> by lazy {
        val r = .985f; val n = 72
        listOf(
            Part(Shaper().ring(Outline.circle(r + .02f, n), Outline.circle(r - .035f, n), -.10f, .004f).mesh(), Surface.PLASTIC, 0x8D8A87),
            Part(Shaper().sheet(Outline.circle(r, n), -.10f).mesh(), Surface.PLASTIC, 0x2B2A2C),
            Part(Shaper().ring(Outline.circle(.94f, n), Outline.circle(.925f, n), -.10f, -.092f).ring(Outline.circle(.40f, n), Outline.circle(.385f, n), -.10f, -.092f).mesh(), Surface.PLASTIC, 0x424145),
            Part(Shaper().solid(Outline.circle(.145f, 40), -.10f, -.035f, .015f).mesh(), Surface.PLASTIC, 0x4A494D),
            Part(Shaper().solid(Outline.circle(.085f, 32), -.04f, .015f, .015f).mesh(), Surface.PLASTIC, 0x77757A))
    }
    private val lidUnder: List<Part> by lazy {
        val n = 72
        listOf(Part(Shaper().sheet(Outline.circle(.985f, n), -.055f, front = false).ring(Outline.circle(.985f, n), Outline.circle(.96f, n), -.075f, -.006f).mesh(), Surface.PLASTIC, 0xA8A5A2),
            Part(Shaper().ring(Outline.circle(.80f, n), Outline.circle(.77f, n), -.066f, -.055f).ring(Outline.circle(.30f, n), Outline.circle(.20f, n), -.085f, -.055f).mesh(), Surface.PLASTIC, 0x918E8B))
    }
    /** The painted lid as a round sheet: each point looks where the picture has it. */
    private fun lidTop(id: String, d: Dock, right: P, back: P): Part = sheets.getOrPut("$id:lid") {
        Part(Shaper().sheet(Outline.circle(1f, 72), 0f).mapped { x, y -> P((d.at.x + right.x * x + back.x * y) / d.w, (d.at.y + right.y * x + back.y * y) / d.h) }.mesh(), Surface.PHOTO, 0xFFFFFF, Picture.CONSOLE)
    }

    /** The game's cover on a handheld's glass, corners rounded, bent to its place. */
    private fun lit(id: String, d: Dock): Part = sheets.getOrPut("$id:screen") {
        val (a, b, c, e) = d.screen
        fun at(u: Float, v: Float) = P(mix(mix(a.x, b.x, u), mix(e.x, c.x, u), v), d.h - mix(mix(a.y, b.y, u), mix(e.y, c.y, u), v))
        Part(Shaper().sheet(Outline.round(1f, 1f, .035f, 5, .5f, .5f), 0f).placed { x, y -> at(x, 1 - y) }.mesh(), Surface.SCREEN, 0xFFFFFF, Picture.FRONT)
    }
}
