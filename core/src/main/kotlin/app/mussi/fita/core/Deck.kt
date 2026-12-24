package app.mussi.fita.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** A console as a real thing: what stays put, and what turns, slides or lights up. Measured in metres. */
class Deck(val id: String, val bits: List<Bit>) {
    enum class Moves { BODY, DOOR, POWER, RESET, TRAY, LIGHT }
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
 * and stands where the box stood; its door opens, the game goes in, the door
 * shuts, and the power button goes down.
 */
object Decks {
    const val COMES = .58f; const val IN = 1.00f; const val HOME = 1.12f; const val SHUTS = 1.36f; const val POWER = 1.44f
    const val LOOKS = 1.52f; const val LIT = 1.78f; const val FILLS = 2.55f; const val ALL = 2.95f
    val cues = listOf(COMES - .14f to Shelf.Cue.DOOR, IN - .16f to Shelf.Cue.SLOT, SHUTS - .03f to Shelf.Cue.SHUT, POWER - .02f to Shelf.Cue.POWER, LIT to Shelf.Cue.SCREEN)
    private const val SCALE = 8.8f; private const val YAW = -17f

    class Scene(val draws: List<Draw>, val shade: Shade)

    /** [hand] is where the game hangs: x, y, z, size, turn, tip. */
    fun scene(deck: Deck, media: MediaModel, game: Int, hand: FloatArray, t: Float): Scene {
        val x = .10f + 5.4f * (1 - ease(t, .02f, COMES)); val z = .22f
        val stand = Mat4.move(x, .005f, z) * Mat4.rotY(YAW) * Mat4.scale(SCALE)
        val door = -88f * (ease(t, COMES - .16f, COMES + .10f) - ease(t, HOME + .02f, SHUTS))
        val push = ease(t, POWER - .12f, POWER) * .0022f
        val draws = ArrayList<Draw>()
        for (b in deck.bits) {
            val p = b.pivot
            val at = when (b.moves) {
                Deck.Moves.DOOR -> stand * Mat4.move(p[0], p[1], p[2]) * Mat4.rotX(door)
                Deck.Moves.POWER -> stand * Mat4.move(p[0], p[1], p[2] - push)
                else -> stand * Mat4.move(p[0], p[1], p[2])
            }
            draws += Draw(b.part, at, game, 1f, if (b.moves == Deck.Moves.LIGHT) (if (t > POWER) 3.2f else .35f) else 1f)
        }
        // The game: turned label up, its foot first, through the door, then down.
        val over = ease(t, .04f, COMES + .06f); val inside = ease(t, COMES + .04f, IN); val down = ease(t, IN, HOME)
        val long = media.height * .1f
        val there = stand.point(-.025f, mix(.070f, .060f, down), mix(.190f, .088f - long / 2, inside))
        val there0 = Mat4.move(mix(hand[0], there[0], over), mix(hand[1], there[1], over) + .35f * sin(over * PI.toFloat()), mix(hand[2], there[2], over))
        val at = there0 * Mat4.rotY(mix(hand[4], YAW + 180f, over)) * Mat4.rotX(mix(hand[5], -90f, over)) * Mat4.scale(mix(hand[3], SCALE * .1f, over))
        for (part in media.parts) draws += Draw(part, at, game, 1f, mix(1f, .62f, inside))
        return Scene(draws, Shade(x, z, .26f * SCALE, .205f * SCALE, YAW, .75f))
    }
}
