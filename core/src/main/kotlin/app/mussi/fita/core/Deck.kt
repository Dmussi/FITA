package app.mussi.fita.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** A console as a real thing: what stays put, and what turns, slides or lights up. Measured in metres. */
class Deck(val id: String, val bits: List<Bit>) {
    enum class Moves { BODY, DOOR, POWER, RESET, TRAY, LIGHT, OPEN }
    class Bit(val moves: Moves, val part: Part, val pivot: FloatArray)

    companion object {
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
                Bit(moves, Part(Mesh(v, ShortArray(sides * 3) { b.short }), if (moves == Moves.LIGHT || shiny) Surface.SHINY else Surface.SHELL, colour), pivot)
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

    enum class Kind { /** A door in the front, the cartridge lying down. */ FRONT, /** From above, through a flap that gives way. */ TOP, /** A disc under a lid. */ LID }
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
    )
    private val ways = mapOf(
        "nes" to Way(Kind.FRONT, 8.8f, -17f, .22f, -88f, floatArrayOf(-.025f, .070f, .190f), floatArrayOf(-.025f, .060f, .0215f), floatArrayOf(0f, 0f, -.0022f), .26f, .205f),
        "snes" to Way(Kind.TOP, 8.4f, -21f, .10f, 86f, floatArrayOf(0f, .128f, -.031f), floatArrayOf(0f, .078f, -.031f), floatArrayOf(0f, .0004f, -.0035f), .204f, .247f, floatArrayOf(3.15f, 5.55f, .74f)),
        "psx" to Way(Kind.LID, 8.2f, -15f, .12f, -72f, floatArrayOf(0f, .110f, .012f), floatArrayOf(0f, .0425f, -.0012f), floatArrayOf(0f, -.0012f, 0f), .27f, .19f, floatArrayOf(3.15f, 5.55f, .62f)),
    )
    operator fun get(id: String): Way? = ways[id]

    fun cues(id: String): List<Pair<Float, Shelf.Cue>> = when (ways[id]?.kind) {
        Kind.TOP -> listOf(IN - .16f to Shelf.Cue.SLOT)
        Kind.LID -> listOf(COMES - .22f to Shelf.Cue.DOOR, IN - .20f to Shelf.Cue.SLOT, SHUTS - .05f to Shelf.Cue.SHUT)
        else -> listOf(COMES - .14f to Shelf.Cue.DOOR, IN - .16f to Shelf.Cue.SLOT, SHUTS - .03f to Shelf.Cue.SHUT)
    } + listOf(POWER - .02f to Shelf.Cue.POWER, LIT to Shelf.Cue.SCREEN)

    class Scene(val draws: List<Draw>, val shade: Shade)

    /** [hand] is where the game hangs: x, y, z, size, turn, tip, spin. */
    fun scene(deck: Deck, media: MediaModel, game: Int, hand: FloatArray, t: Float): Scene {
        val way = ways[deck.id] ?: ways.getValue("nes")
        val x = .10f + 5.4f * (1 - ease(t, .02f, COMES))
        val stand = Mat4.move(x, .005f, way.z) * Mat4.rotY(way.turn) * Mat4.scale(way.scale)
        val inside = ease(t, COMES + .04f, IN); val down = ease(t, IN, HOME)
        val door = way.opens * when (way.kind) {
            Kind.FRONT -> ease(t, COMES - .16f, COMES + .10f) - ease(t, HOME + .02f, SHUTS)
            // The cartridge's foot pushes it.
            Kind.TOP -> ease(inside, .02f, .50f)
            Kind.LID -> ease(t, COMES - .24f, COMES + .06f) - ease(t, HOME - .02f, SHUTS)
        }
        val push = ease(t, POWER - .12f, POWER)
        val opening = if (way.kind != Kind.LID) 0f else ease(t, COMES - .34f, COMES - .24f) - ease(t, COMES - .10f, COMES + .05f)
        val draws = ArrayList<Draw>()
        for (b in deck.bits) {
            val p = b.pivot
            val at = when (b.moves) {
                Deck.Moves.DOOR -> stand * Mat4.move(p[0], p[1], p[2]) * Mat4.rotX(door)
                Deck.Moves.POWER -> stand * Mat4.move(p[0] + way.press[0] * push, p[1] + way.press[1] * push, p[2] + way.press[2] * push)
                Deck.Moves.OPEN -> stand * Mat4.move(p[0], p[1] - .0014f * opening, p[2])
                else -> stand * Mat4.move(p[0], p[1], p[2])
            }
            draws += Draw(b.part, at, game, 1f, if (b.moves == Deck.Moves.LIGHT) (if (t > POWER) 3.2f else .35f) else 1f)
        }
        // The game: from your hand to its place before the opening, then in.
        val over = ease(t, .04f, COMES + .06f)
        val a = way.before; val b = way.after
        val there = when (way.kind) {
            // Its foot first, through the door, then pushed down.
            Kind.FRONT -> stand.point(b[0], mix(a[1], b[1], down), mix(a[2], b[2], inside))
            else -> stand.point(mix(a[0], b[0], inside), mix(a[1], b[1], inside), mix(a[2], b[2], inside))
        }
        val turn = way.turn + if (way.kind == Kind.FRONT) 180f else 0f
        val tip = if (way.kind == Kind.TOP) 0f else -90f
        val spin = if (media.round) mix(hand[6], 60f, over) + 1500f * max(0f, t - HOME).let { it * it } else hand[6] * (1 - over)
        val at = Mat4.move(mix(hand[0], there[0], over), mix(hand[1], there[1], over) + (if (way.kind == Kind.FRONT) .35f else .12f) * sin(over * PI.toFloat()), mix(hand[2], there[2], over)) *
            Mat4.rotY(mix(hand[4], turn, over)) * Mat4.rotX(mix(hand[5], tip, over)) * Mat4.rotZ(-spin) * Mat4.scale(mix(hand[3], way.scale * .1f, over))
        val dim = when (way.kind) { Kind.FRONT -> .62f; Kind.TOP -> .94f; Kind.LID -> .86f }
        for (part in media.parts) draws += Draw(part, at, game, 1f, mix(1f, dim, inside))
        return Scene(draws, Shade(x, way.z, way.wide * way.scale, way.deep * way.scale, way.turn, .75f))
    }
}
