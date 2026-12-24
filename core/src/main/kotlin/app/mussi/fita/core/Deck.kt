package app.mussi.fita.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** A console as a real thing: what stays put, and what turns, slides or lights up. Measured in metres. */
class Deck(val id: String, val bits: List<Bit>) {
    enum class Moves { BODY, DOOR, POWER, RESET, TRAY, LIGHT, OPEN, /** A screen of its own. */ SCREEN, /** One on its lid. */ TOP }
    class Bit(val moves: Moves, val part: Part, val pivot: FloatArray, /** A screen with the game on it. */ val lit: Part? = null) {
        /** A light all along a slot, not a little lamp. */
        val strip = moves == Moves.LIGHT && part.mesh.corners.let { c -> (c.indices step 8).maxOf { c[it] } > .03f }
        /** A flap hangs behind its hinge or before it: which way it gives. */
        val gives = part.mesh.corners.let { c -> if ((2 until c.size step 8).sumOf { c[it].toDouble() } < 0) -1f else 1f }
    }

    companion object {
        /** The same screen, a hair nearer, with the cover on it: its top is where it is highest or farthest. */
        private fun lit(v: FloatArray, order: ShortArray, moves: Moves, two: Boolean): Part {
            val c = v.copyOf(); val at = c.indices step 8
            fun up(i: Int) = v[i + 1] - v[i + 2]
            val l = at.minOf { v[it] }; val r = at.maxOf { v[it] }; val low = at.minOf(::up); val high = at.maxOf(::up)
            for (i in at) {
                val n = if (v[i + 4] + v[i + 5] < 0) -1f else 1f
                for (k in 0..2) { c[i + 3 + k] = v[i + 3 + k] * n; c[i + k] += c[i + 3 + k] * .0002f }
                c[i + 6] = (v[i] - l) / (r - l); c[i + 7] = (high - up(i)) / (high - low)
            }
            return Part(Mesh(c, order), Surface.SCREEN, 0xFFFFFF, if (moves == Moves.TOP || !two) Picture.PLAY else Picture.PLAY_LOW)
        }

        /** Reads what tools/decks/pack.py wrote. */
        fun read(id: String, bytes: ByteArray): Deck {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == 0x314B4446) { "Not a console" }
            return Deck(id, List(b.int) {
                val name = String(ByteArray(b.get().toInt()).also { b.get(it) })
                val pivot = FloatArray(3) { b.float }; val low = FloatArray(3) { b.float }; val size = b.float
                val colour = b.int; val shiny = b.get().toInt() == 1; val count = b.int; val sides = b.int
                val v = FloatArray(count * 8)
                for (i in 0 until count) for (k in 0..2) v[i * 8 + k] = low[k] + (b.short.toInt() and 0xFFFF) / 65535f * size
                for (i in 0 until count) for (k in 0..2) v[i * 8 + 3 + k] = b.get() / 127f
                // How much light reaches it rides on the normal's length.
                for (i in 0 until count) { val s = max(.02f, (b.get().toInt() and 0xFF) / 255f); val l = sqrt(v[i * 8 + 3] * v[i * 8 + 3] + v[i * 8 + 4] * v[i * 8 + 4] + v[i * 8 + 5] * v[i * 8 + 5]).coerceAtLeast(.01f); for (k in 3..5) v[i * 8 + k] *= s / l }
                // The plastic's grain, by place.
                for (i in 0 until count) { v[i * 8 + 6] = (v[i * 8] + v[i * 8 + 1] * .37f) * 8f; v[i * 8 + 7] = (v[i * 8 + 2] + v[i * 8 + 1] * .81f) * 8f }
                val moves = Moves.entries.first { it.name == name }
                val order = ShortArray(sides * 3) { b.short }
                Bit(moves, Part(Mesh(v, order), if (moves == Moves.LIGHT || shiny) Surface.SHINY else Surface.SHELL, colour), pivot, if (moves == Moves.SCREEN || moves == Moves.TOP) lit(v, order, moves, Decks[id]?.opens != 0f) else null)
            })
        }
    }
}

/**
 * How a game goes into a real console, second by second. The console comes in
 * and stands where the box stood; it opens, the game goes in, and the power
 * button goes down.
 */
object Decks {
    const val COMES = .58f; const val IN = 1.00f; const val HOME = 1.12f; const val SHUTS = 1.36f; const val POWER = 1.44f
    const val LOOKS = 1.52f; const val LIT = 1.78f; const val FILLS = 2.55f; const val ALL = 2.95f

    /** How far a tray comes out. */
    private const val TRAY = .136f

    enum class Kind { /** A door in the front, the cartridge lying down. */ FRONT, /** From above, through a flap that gives way. */ TOP, /** A disc under a lid. */ LID, /** A handheld: in at its top edge, and on its own screen. */ HAND, /** A disc, swallowed from the front. */ SLOT, /** A disc on a tray that comes out for it. */ TRAY }
    /** One console's own measures, in metres on its model. */
    class Way(
        val kind: Kind, val scale: Float, val turn: Float, val z: Float,
        /** How far its door, flap or lid turns. */
        val opens: Float,
        /** Where the game hangs, ready to go in, and where it ends. */
        val before: FloatArray, val after: FloatArray,
        /** How the power button moves. */
        val press: FloatArray,
        val wide: Float, val deep: Float,
        /** Where it is looked at from: how high, how far, and at what height. */
        val eye: FloatArray = floatArrayOf(2.45f, 5.9f, .60f),
        /** Its cartridges against FITA's, which are a little generous. */
        val size: Float = 1f,
        /** A handheld is held up to you: how far it leans while the game goes in, and after. */
        val leans: Float = 0f, val rests: Float = leans, val foot: Float = .041f,
        /** Its model stands, screen towards you, instead of lying on its back. */
        val stands: Boolean = false,
        /** A slot that is not upright: how far its cartridge leans towards you. */
        val slope: Float = 0f,
        /** A handheld's little door, open only while the game goes in: how far, and around which line. */
        val flap: Float = 0f, val hinge: Char = 'x',
        /** A game that goes in lying on its side, and how thick it is against FITA's own. */
        val roll: Float = 0f, val thin: Float = 1f,
        /** How much light still reaches it inside. */
        val seen: Float? = null,
    )
    private val ways = mapOf(
        "nes" to Way(Kind.FRONT, 8.8f, -17f, .22f, -88f, floatArrayOf(-.025f, .070f, .190f), floatArrayOf(-.025f, .060f, .0215f), floatArrayOf(0f, 0f, -.0022f), .26f, .205f),
        "snes" to Way(Kind.TOP, 8.4f, -21f, .10f, 86f, floatArrayOf(0f, .128f, -.031f), floatArrayOf(0f, .078f, -.031f), floatArrayOf(0f, .0004f, -.0035f), .204f, .247f, floatArrayOf(3.15f, 5.55f, .74f)),
        "psx" to Way(Kind.LID, 8.2f, -15f, .12f, -72f, floatArrayOf(0f, .110f, .012f), floatArrayOf(0f, .0425f, -.0012f), floatArrayOf(0f, -.0012f, 0f), .27f, .19f, floatArrayOf(3.15f, 5.55f, .62f)),
        "mastersystem" to Way(Kind.TOP, 6.5f, -15f, .15f, 84f, floatArrayOf(.0515f, .116f, -.0645f), floatArrayOf(.0515f, .072f, -.0645f), floatArrayOf(0f, 0f, -.0012f), .365f, .17f, floatArrayOf(3.0f, 5.6f, .66f), .84f),
        "megadrive" to Way(Kind.TOP, 7.8f, -17f, .10f, 84f, floatArrayOf(.034f, .110f, -.047f), floatArrayOf(.034f, .0675f, -.047f), floatArrayOf(0f, 0f, -.0035f), .28f, .21f, floatArrayOf(3.15f, 5.55f, .66f), .90f),
        "n64" to Way(Kind.TOP, 7.8f, -17f, .10f, 84f, floatArrayOf(0f, .121f, -.0444f), floatArrayOf(0f, .0655f, -.0444f), floatArrayOf(0f, 0f, -.006f), .26f, .19f, floatArrayOf(3.15f, 5.55f, .74f)),
        "atari2600" to Way(Kind.TOP, 6.6f, -14f, .10f, 0f, floatArrayOf(0f, .140f, .0022f), floatArrayOf(0f, .0895f, -.0239f), floatArrayOf(0f, .002f, -.004f), .346f, .23f, floatArrayOf(2.9f, 5.65f, .74f), .80f, slope = 27.4f),
        "gc" to Way(Kind.LID, 8.6f, -19f, .10f, -76f, floatArrayOf(0f, .172f, .022f), floatArrayOf(0f, .0868f, .0102f), floatArrayOf(0f, -.0010f, 0f), .15f, .17f, floatArrayOf(3.35f, 5.45f, .88f)),
        "dreamcast" to Way(Kind.LID, 8.4f, -17f, .08f, -72f, floatArrayOf(0f, .130f, .012f), floatArrayOf(0f, .0572f, -.0001f), floatArrayOf(0f, -.0012f, 0f), .19f, .195f, floatArrayOf(3.2f, 5.5f, .72f)),
        "ps2" to Way(Kind.TRAY, 7.2f, -16f, -.05f, 0f, floatArrayOf(.066f, .130f, .146f), floatArrayOf(.066f, .0528f, .010f), floatArrayOf(0f, 0f, -.0010f), .30f, .18f, floatArrayOf(3.0f, 5.6f, .66f)),
        "wii" to Way(Kind.SLOT, 8.4f, -21f, -.05f, 0f, floatArrayOf(0f, .0319f, .182f), floatArrayOf(0f, .0319f, .030f), floatArrayOf(0f, 0f, -.0008f), .157f, .215f, floatArrayOf(2.8f, 5.7f, .58f)),
        "gba" to Way(Kind.HAND, 14f, -9f, .45f, 0f, floatArrayOf(0f, .0095f, -.082f), floatArrayOf(0f, .0095f, -.0235f), floatArrayOf(.004f, 0f, 0f), .145f, .05f, floatArrayOf(2.0f, 5.9f, .78f), leans = 62f),
        "nds" to Way(Kind.HAND, 14f, -9f, .45f, 135f, floatArrayOf(0f, .0069f, -.058f), floatArrayOf(0f, .0069f, .0025f), floatArrayOf(0f, 0f, -.0015f), .133f, .05f, floatArrayOf(2.1f, 5.9f, .72f), leans = 60f, rests = 20f, foot = .0604f),
        "3ds" to Way(Kind.HAND, 14f, -9f, .45f, 135f, floatArrayOf(-.010f, .0058f, -.055f), floatArrayOf(-.010f, .0058f, .0045f), floatArrayOf(0f, -.0006f, 0f), .134f, .05f, floatArrayOf(2.1f, 5.9f, .72f), leans = 60f, rests = 20f, foot = .060f),
        "gb" to Way(Kind.HAND, 9.6f, -14f, .35f, 0f, floatArrayOf(0f, .178f, -.0097f), floatArrayOf(0f, .1135f, -.0097f), floatArrayOf(.004f, 0f, 0f), .09f, .05f, floatArrayOf(1.9f, 6.1f, .95f), leans = -10f, foot = 0f, stands = true),
        "gbc" to Way(Kind.HAND, 10.4f, -14f, .35f, 0f, floatArrayOf(0f, .163f, -.0032f), floatArrayOf(0f, .0985f, -.0032f), floatArrayOf(0f, .003f, 0f), .078f, .045f, floatArrayOf(1.9f, 6.1f, .95f), leans = -10f, foot = 0f, stands = true),
        // Its card lies down in the hollow and slides on, contacts first.
        "pcengine" to Way(Kind.SLOT, 9.4f, -17f, .12f, 0f, floatArrayOf(0f, .0223f, .158f), floatArrayOf(0f, .0223f, .0130f), floatArrayOf(.0095f, 0f, 0f), .135f, .131f, floatArrayOf(3.35f, 5.45f, .56f), seen = .95f),
        "gamegear" to Way(Kind.HAND, 10.2f, -11f, .40f, 0f, floatArrayOf(0f, .163f, -.0128f), floatArrayOf(0f, .0705f, -.0128f), floatArrayOf(.004f, 0f, 0f), .21f, .06f, floatArrayOf(2.2f, 5.9f, .74f), leans = 16f, rests = -9f, foot = .020f, stands = true, thin = .98f),
        "ngp" to Way(Kind.HAND, 14.5f, -11f, .40f, 0f, floatArrayOf(0f, .108f, -.0067f), floatArrayOf(0f, .0570f, -.0067f), floatArrayOf(0f, 0f, -.0007f), .122f, .04f, floatArrayOf(2.2f, 5.9f, .72f), .64f, leans = 16f, rests = -9f, foot = .012f, stands = true),
        "wonderswan" to Way(Kind.HAND, 14.5f, -11f, .40f, 0f, floatArrayOf(0f, .105f, -.0034f), floatArrayOf(0f, .0460f, -.0034f), floatArrayOf(.004f, 0f, 0f), .121f, .04f, floatArrayOf(2.2f, 5.9f, .72f), leans = 16f, rests = -9f, foot = .012f, stands = true, thin = .6f),
        "switch" to Way(Kind.HAND, 9.4f, -11f, .40f, 0f, floatArrayOf(.0565f, .131f, -.0021f), floatArrayOf(.0565f, .0818f, -.0021f), floatArrayOf(0f, -.0006f, 0f), .239f, .04f, floatArrayOf(2.2f, 5.9f, .66f), leans = 16f, rests = -9f, foot = .014f, stands = true, flap = 112f, hinge = 'z'),
        "psp" to Way(Kind.HAND, 12.4f, -11f, .40f, 0f, floatArrayOf(0f, .122f, -.0045f), floatArrayOf(0f, .0385f, -.0045f), floatArrayOf(0f, .003f, 0f), .17f, .04f, floatArrayOf(2.3f, 5.9f, .62f), leans = 26f, rests = -9f, foot = .012f, stands = true, flap = -24f),
        "lynx" to Way(Kind.HAND, 8.6f, -11f, .40f, 0f, floatArrayOf(-.186f, .054f, -.0085f), floatArrayOf(-.0950f, .054f, -.0085f), floatArrayOf(0f, 0f, -.0007f), .273f, .05f, floatArrayOf(2.1f, 5.9f, .62f), leans = 8f, rests = -9f, foot = .019f, stands = true, flap = -58f, hinge = 'y', roll = 90f),
    )
    operator fun get(id: String): Way? = ways[id]

    fun cues(id: String): List<Pair<Float, Shelf.Cue>> = when (ways[id]?.kind) {
        Kind.TOP, Kind.SLOT -> listOf(IN - .16f to Shelf.Cue.SLOT)
        Kind.TRAY -> listOf(COMES - .28f to Shelf.Cue.DOOR, .72f to Shelf.Cue.SLOT, SHUTS - .06f to Shelf.Cue.SHUT)
        Kind.LID -> listOf(COMES - .22f to Shelf.Cue.DOOR, IN - .20f to Shelf.Cue.SLOT, SHUTS - .05f to Shelf.Cue.SHUT)
        Kind.HAND -> if (ways.getValue(id).flap != 0f) listOf(COMES - .14f to Shelf.Cue.DOOR, IN - .20f to Shelf.Cue.SLOT, SHUTS - .05f to Shelf.Cue.SHUT) else listOf(IN - .20f to Shelf.Cue.SLOT) + if (ways.getValue(id).opens != 0f) listOf(HOME + .10f to Shelf.Cue.DOOR) else emptyList()
        else -> listOf(COMES - .14f to Shelf.Cue.DOOR, IN - .16f to Shelf.Cue.SLOT, SHUTS - .03f to Shelf.Cue.SHUT)
    } + listOf(POWER - .02f to Shelf.Cue.POWER) + if (ways[id]?.kind == Kind.HAND) emptyList() else listOf(LIT to Shelf.Cue.SCREEN)

    class Scene(val draws: List<Draw>, val shade: Shade, /** A handheld's screen: its middle, what it faces, and its size. */ val screen: FloatArray? = null)

    /** [hand] is where the game hangs: x, y, z, size, turn, tip, spin. */
    fun scene(deck: Deck, media: MediaModel, game: Int, hand: FloatArray, t: Float): Scene {
        val way = ways[deck.id] ?: ways.getValue("nes")
        val x = .10f + 5.4f * (1 - ease(t, .02f, COMES))
        val hand0 = way.kind == Kind.HAND
        val unfold = if (way.opens == 0f) 1f else ease(t, HOME, POWER)
        val lean = if (hand0) mix(way.leans, way.rests, ease(t, HOME, POWER)) else 0f
        // Its lower edge stays on the shelf however far it leans.
        val foot = if (hand0) way.foot * way.scale * abs(sin(lean * PI.toFloat() / 180f)) + .015f else .005f
        val stand = Mat4.move(x, foot, way.z) * Mat4.rotY(way.turn) * Mat4.rotX(lean) * Mat4.scale(way.scale)
        val inside = ease(t, COMES + .04f, IN); val down = ease(t, IN, HOME)
        val door = way.opens * when (way.kind) {
            Kind.FRONT -> ease(t, COMES - .16f, COMES + .10f) - ease(t, HOME + .02f, SHUTS)
            // The cartridge's foot pushes it.
            Kind.TOP -> ease(inside, .02f, .50f)
            // Shut until the card is in: its model is open.
            Kind.HAND -> if (way.flap != 0f) 0f else 1 - unfold
            Kind.SLOT, Kind.TRAY -> 0f
            Kind.LID -> ease(t, COMES - .24f, COMES + .06f) - ease(t, HOME - .02f, SHUTS)
        }
        val flap = way.flap * (ease(t, COMES - .20f, COMES + .06f) - ease(t, HOME - .02f, SHUTS))
        val push = ease(t, POWER - .12f, POWER)
        val opening = if (way.kind != Kind.LID) 0f else ease(t, COMES - .34f, COMES - .24f) - ease(t, COMES - .10f, COMES + .05f)
        val on = if (hand0) ease(t, POWER, POWER + .18f) else 0f; var screen: FloatArray? = null
        // How far the tray is out: the game waits above it, lies down, and rides in.
        val out = if (way.kind != Kind.TRAY) 0f else TRAY * (ease(t, COMES - .28f, COMES + .06f) - ease(t, .88f, SHUTS))
        val draws = ArrayList<Draw>()
        for (b in deck.bits) {
            val p = b.pivot
            val at = if (b.moves == Deck.Moves.DOOR && way.flap != 0f) stand * Mat4.move(p[0], p[1], p[2]) * when (way.hinge) { 'x' -> Mat4.rotX(flap); 'y' -> Mat4.rotY(flap); else -> Mat4.rotZ(flap) }
            else when (b.moves) {
                Deck.Moves.DOOR, Deck.Moves.TOP -> stand * Mat4.move(p[0], p[1], p[2]) * Mat4.rotX(if (way.kind == Kind.TOP) door * b.gives else door)
                Deck.Moves.POWER -> stand * Mat4.move(p[0] + way.press[0] * push, p[1] + way.press[1] * push, p[2] + way.press[2] * push)
                Deck.Moves.OPEN -> stand * Mat4.move(p[0], p[1] - .0014f * opening, p[2])
                Deck.Moves.TRAY -> stand * Mat4.move(p[0], p[1], p[2] + out)
                // A slot's light comes on as it takes the disc, and is seen all along its edge.
                Deck.Moves.LIGHT -> stand * Mat4.move(p[0], p[1], p[2] + if (b.strip) .0007f else 0f) * Mat4.scale(1f, if (b.strip) 3.2f else 1f, 1f)
                else -> stand * Mat4.move(p[0], p[1], p[2])
            }
            val glow = if (b.strip) mix(.5f, 4.5f, ease(t, COMES, COMES + .2f)) * (1 - .25f * (1 + sin(t * 9f)) / 2) else if (t > POWER) 3.2f else .35f
            draws += Draw(b.part, at, game, 1f, if (b.moves == Deck.Moves.LIGHT) glow else 1f)
            val lit = b.lit
            if (lit != null && on > 0f) draws += Draw(lit, at, game, on, 1f)
            // The one to look at is the upper one.
            if (lit != null && (screen == null || b.moves == Deck.Moves.TOP)) screen = facing(lit.mesh, at)
        }
        // The game: from your hand to its place before the opening, then in.
        val over = ease(t, .04f, COMES + .06f)
        val a = way.before; val b = way.after
        val there = when (way.kind) {
            // Its foot first, through the door, then pushed down.
            Kind.FRONT -> stand.point(b[0], mix(a[1], b[1], down), mix(a[2], b[2], inside))
            Kind.TRAY -> stand.point(b[0], mix(a[1], b[1], ease(t, COMES + .06f, .86f)), b[2] + if (t < COMES) TRAY else out)
            else -> stand.point(mix(a[0], b[0], inside), mix(a[1], b[1], inside), mix(a[2], b[2], inside))
        }
        val turn = way.turn + if (way.kind == Kind.FRONT) 180f else 0f
        val tip = when (way.kind) { Kind.TOP -> way.slope; Kind.HAND -> if (way.stands) lean else lean - 90f; else -> -90f }
        val spin = if (media.round) mix(hand[6], 60f, over) + 1500f * max(0f, t - HOME).let { it * it } else mix(hand[6], -way.roll, over)
        val at = Mat4.move(mix(hand[0], there[0], over), mix(hand[1], there[1], over) + (if (way.kind == Kind.FRONT) .35f else .12f) * sin(over * PI.toFloat()), mix(hand[2], there[2], over)) *
            Mat4.rotY(mix(hand[4], turn, over)) * Mat4.rotX(mix(hand[5], tip, over)) * Mat4.rotZ(-spin) * mix(hand[3], way.scale * way.size * .1f, over).let { Mat4.scale(it, it, it * mix(1f, way.thin, over)) }
        val dim = way.seen ?: when (way.kind) { Kind.FRONT -> .62f; Kind.TOP -> .94f; Kind.LID -> .86f; Kind.HAND -> .90f; Kind.SLOT -> .75f; Kind.TRAY -> 1f - .3f * ease(t, HOME, SHUTS) }
        for (part in media.parts) draws += Draw(part, at, game, 1f, mix(1f, dim, inside))
        return Scene(draws, Shade(x, way.z, way.wide * way.scale, way.deep * way.scale, way.turn, if (hand0) .5f else .75f), screen)
    }

    /** Where a screen is in the room: middle, facing, width, height. */
    private fun facing(m: Mesh, at: Mat4): FloatArray {
        val c = m.corners; val all = (c.indices step 8).toList()
        fun corner(u: Float, v: Float) = all.minByOrNull { abs(c[it + 6] - u) + abs(c[it + 7] - v) }!!.let { at.point(c[it], c[it + 1], c[it + 2]) }
        val a = corner(0f, 0f); val b = corner(1f, 0f); val d = corner(0f, 1f); val e = corner(1f, 1f)
        fun long(p: FloatArray, q: FloatArray) = sqrt((0..2).sumOf { ((p[it] - q[it]) * (p[it] - q[it])).toDouble() }).toFloat()
        val r = FloatArray(3) { b[it] - a[it] }; val u = FloatArray(3) { a[it] - d[it] }
        val n = floatArrayOf(r[1] * u[2] - r[2] * u[1], r[2] * u[0] - r[0] * u[2], r[0] * u[1] - r[1] * u[0]); val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        return floatArrayOf((a[0] + e[0]) / 2, (a[1] + e[1]) / 2, (a[2] + e[2]) / 2, n[0] / l, n[1] / l, n[2] / l, long(a, b), long(a, d))
    }
}
