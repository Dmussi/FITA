package app.mussi.fita.core

import kotlin.math.*

/**
 * The console a game goes into, standing on the shelf. Plain shapes in the
 * proportions and colours of the real ones, in units of 100 mm, with no
 * maker's marks. x runs across, y up from the shelf, z towards you.
 */
class Deck(
    val parts: List<Part>,
    /** Shown once the game is in: lights, and a handheld's screen. */
    val lit: List<Part>,
    /** Turns on its back edge at [hinge] (y, z) when a disc is in. */
    val lid: List<Part>, val hinge: Pair<Float, Float>,
    /** Where the media goes in, and how much of it does. */
    val mouth: Float, val mouthZ: Float, val sinks: Float,
    /** How big it is shown, and its media against it. */
    val scale: Float, val media: Float,
    /** Leaning back, as a handheld on a stand. */
    val lean: Float, val flat: Boolean, val width: Float, val depth: Float,
    /** Takes its disc in at the front: how far out the tray comes. */
    val out: Float = 0f,
)

object Decks {
    private val made = java.util.concurrent.ConcurrentHashMap<String, Deck>()
    /** [cover]: the shape of the game's cover, which a handheld's screen shows. */
    fun of(system: GameSystem, cover: Float): Deck { val c = (cover * 10).roundToInt() / 10f; return made.getOrPut("${system.id}:$c") { make(system, c) } }

    private val UP = Mat4.rotX(-90f)
    private const val DARK = 0x0B0B0E

    /** Collects a console's parts. */
    private class Kit {
        val parts = ArrayList<Part>(); val lit = ArrayList<Part>(); val lid = ArrayList<Part>()
        fun add(s: Shaper, colour: Int, surface: Surface = Surface.PLASTIC, to: MutableList<Part> = parts) { to += Part(s.mesh(), surface, colour) }
        /** Lying: [w] across, [d] deep, from [y0] up to [y1]. */
        fun slab(w: Float, d: Float, y0: Float, y1: Float, colour: Int, x: Float = 0f, z: Float = 0f, r: Float = .06f, bevel: Float = .02f, surface: Surface = Surface.PLASTIC, to: MutableList<Part> = parts) =
            add(Shaper().solid(Outline.round(w, d, max(r, bevel * 1.5f), 6, x, -z), y0, y1, bevel).turned(UP), colour, surface, to)
        /** The same with an opening through it, dark inside. */
        fun open(w: Float, d: Float, y0: Float, y1: Float, colour: Int, holeW: Float, holeD: Float, holeZ: Float, z: Float = 0f, r: Float = .06f, bevel: Float = .025f) {
            add(Shaper().tray(Outline.round(w, d, max(r, bevel * 1.5f), 6, 0f, -z), Outline.round(holeW, holeD, .012f, 6, 0f, -holeZ), y0, y1, bevel).turned(UP), colour)
            add(Shaper().ring(Outline.round(holeW + .002f, holeD + .002f, .012f, 6, 0f, -holeZ), Outline.round(holeW - .006f, holeD - .006f, .012f, 6, 0f, -holeZ), y0, y1 - .012f).turned(UP), DARK, Surface.MATTE)
            add(Shaper().sheet(Outline.round(holeW, holeD, .012f, 6, 0f, -holeZ), y0 + .01f).turned(UP), DARK, Surface.MATTE)
        }
        /** On the front, [z] being the surface it stands on. */
        fun front(w: Float, h: Float, x: Float, y: Float, z: Float, colour: Int, t: Float = .015f, r: Float = .02f, surface: Surface = Surface.PLASTIC, to: MutableList<Part> = parts) =
            add(Shaper().solid(Outline.round(w, h, r, 6, x, y), z - .004f, z + t, min(.008f, min(t * .5f, r * .6f))), colour, surface, to)
        fun knob(radius: Float, x: Float, y: Float, z: Float, colour: Int, t: Float = .03f, to: MutableList<Part> = parts) =
            add(Shaper().solid(Outline.circle(radius, 28).map { P(it.x + x, it.y + y) }, z - .004f, z + t, min(.012f, t * .4f)), colour, Surface.PLASTIC, to)
        /** A round thing lying on top. */
        fun plate(radius: Float, x: Float, z: Float, y0: Float, y1: Float, colour: Int, bevel: Float = .012f, surface: Surface = Surface.PLASTIC, to: MutableList<Part> = parts) =
            add(Shaper().solid(Outline.circle(radius, 64).map { P(it.x + x, it.y - z) }, y0, y1, bevel).turned(UP), colour, surface, to)
        fun hoop(outer: Float, inner: Float, z: Float, y0: Float, y1: Float, colour: Int, to: MutableList<Part> = parts) =
            add(Shaper().ring(Outline.circle(outer, 64).map { P(it.x, it.y - z) }, Outline.circle(inner, 64).map { P(it.x, it.y - z) }, y0, y1).turned(UP), colour, Surface.PLASTIC, to)
        fun led(x: Float, y: Float, z: Float, off: Int, on: Int, w: Float = .05f, h: Float = .022f) { front(w, h, x, y, z, off, .008f, h / 2, Surface.MATTE); front(w, h, x, y, z + .002f, on, .010f, h / 2, Surface.MATTE, lit) }
        fun port(w: Float, h: Float, x: Float, y: Float, z: Float, rim: Int, hole: Int = DARK) { front(w, h, x, y, z, rim, .018f, h * .4f); front(w * .82f, h * .62f, x, y, z + .012f, hole, .010f, h * .3f, Surface.MATTE) }
    }

    private fun shade(c: Int, by: Float) = Models.shade(c, by)

    private fun make(s: GameSystem, cover: Float): Deck {
        val m = Models.media(s); val w = m.width; val d = m.depth
        return when (s.id) {
            "gb" -> hand(m, cover, Hand(.90f, 1.48f, .30f, 0xC9C5BB, 0x73727C, .0f, 1.06f, .47f, .43f, 0x8B9A3E, bezel = P(.74f, .58f), pad = P(-.25f, .52f), padColour = 0x222226,
                keys = listOf(Key(.31f, .60f, .062f, 0x8E2150), Key(.13f, .52f, .062f, 0x8E2150)), pills = listOf(P(-.10f, .22f), P(.08f, .22f)), foot = .20f, grille = P(.30f, .20f)), .92f)
            "gbc" -> hand(m, cover, Hand(.78f, 1.33f, .27f, 0x8A5FB8, 0x1D1C22, .0f, .94f, .44f, .40f, 0x55602E, bezel = P(.66f, .56f), pad = P(-.21f, .47f), padColour = 0x2A2433,
                keys = listOf(Key(.26f, .53f, .056f, 0x2A2433), Key(.12f, .45f, .056f, 0x2A2433)), pills = listOf(P(-.07f, .27f), P(.07f, .27f)), foot = .16f, grille = P(.25f, .16f)), 1.0f)
            "gba" -> hand(m, cover, Hand(1.44f, .82f, .24f, 0x4A4296, 0x1B1B22, .0f, .44f, .61f, .41f, 0x2C3430, bezel = P(.80f, .56f), pad = P(-.555f, .46f), padColour = 0xC8C8D2,
                keys = listOf(Key(.62f, .49f, .058f, 0xC8C8D2), Key(.50f, .42f, .058f, 0xC8C8D2)), pills = listOf(P(-.56f, .24f), P(-.56f, .16f)), foot = .28f, grille = P(.57f, .20f)), 1.42f)
            "nds" -> hand(m, cover, Hand(1.33f, 1.46f, .20f, 0xE9E9EC, 0x202126, .0f, 1.10f, .63f, .47f, 0x24262C, bezel = P(.70f, .54f), pad = P(-.51f, .43f), padColour = 0xD2D2D8,
                keys = diamond(.51f, .43f, .10f, .038f, List(4) { 0xD2D2D8 }), pills = listOf(P(.50f, .22f)), foot = .07f, second = P(.0f, .36f), fold = .73f), .96f, 1.7f)
            "3ds" -> hand(m, cover, Hand(1.34f, 1.44f, .21f, 0x2A78B8, 0x14151A, .0f, 1.08f, .77f, .46f, 0x1E2026, bezel = P(1.16f, .60f), pad = P(-.51f, .30f), padColour = 0x1E2430, stick = P(-.51f, .52f),
                keys = diamond(.51f, .43f, .10f, .038f, List(4) { 0x1E2430 }), foot = .07f, second = P(.0f, .36f), fold = .73f), .98f, 1.7f)
            "gamegear" -> hand(m, cover, Hand(2.05f, 1.10f, .36f, 0x222327, 0x111115, .0f, .60f, .68f, .52f, 0x2C3030, bezel = P(.98f, .78f), pad = P(-.76f, .62f), padColour = 0x101013,
                keys = listOf(Key(.72f, .52f, .068f, 0x101013), Key(.88f, .60f, .068f, 0x101013), Key(.74f, .80f, .045f, 0x2E5FC4)), foot = .34f), 1.06f)
            "lynx" -> hand(m, cover, Hand(2.30f, 1.02f, .36f, 0x55565B, 0x1A1A1D, .0f, .54f, .74f, .48f, 0x26282A, bezel = P(.94f, .68f), pad = P(-.84f, .58f), padColour = 0x18181B,
                keys = listOf(Key(.84f, .74f, .062f, 0x18181B), Key(.98f, .68f, .062f, 0x18181B), Key(.84f, .32f, .062f, 0x18181B), Key(.98f, .38f, .062f, 0x18181B)), pills = listOf(P(-.56f, .70f), P(-.56f, .38f)), foot = .26f), .98f)
            "ngp" -> hand(m, cover, Hand(1.42f, .92f, .26f, 0x7FA6C6, 0x1E2026, .0f, .50f, .52f, .50f, 0x30342E, bezel = P(.70f, .68f), pad = P(-.52f, .54f), padColour = 0x20242C, stick = P(-.52f, .54f),
                keys = listOf(Key(.46f, .47f, .056f, 0x20242C), Key(.60f, .53f, .056f, 0x20242C)), pills = listOf(P(.54f, .74f)), foot = .20f), 1.34f)
            "wonderswan" -> hand(m, cover, Hand(1.44f, .86f, .24f, 0x2E8FC8, 0xE4E8EC, .02f, .47f, .62f, .42f, 0x2A2C36, bezel = P(.80f, .60f), pad = P(-.55f, .64f), padColour = 0xD6E6F0,
                keys = diamond(-.55f, .30f, .085f, .034f, List(4) { 0xD6E6F0 }) + listOf(Key(.62f, .34f, .05f, 0xD6E6F0), Key(.52f, .24f, .05f, 0xD6E6F0)), pills = listOf(P(-.12f, .09f), P(.0f, .09f)), foot = .26f), 1.38f)
            "psp" -> hand(m, cover, Hand(1.70f, .74f, .22f, 0x17181B, 0x0B0C0F, .0f, .39f, .95f, .54f, 0x14181E, bezel = P(1.02f, .62f), pad = P(-.68f, .44f), padColour = 0x2C2E34, stick = P(-.68f, .16f),
                keys = diamond(.68f, .44f, .10f, .042f, List(4) { 0x2C2E34 }), pills = listOf(P(-.24f, .045f), P(.24f, .045f), P(.38f, .045f)), foot = .36f), 1.28f)
            "switch" -> hand(m, cover, Hand(2.38f, 1.02f, .15f, 0x26272B, 0x0C0D10, .0f, .51f, 1.37f, .77f, 0x101216, bezel = P(1.66f, .94f), pad = null, padColour = 0x26272B, stick = P(-1.02f, .72f), stick2 = P(1.02f, .40f),
                keys = diamond(1.02f, .72f, .095f, .036f, List(4) { 0x1E1F24 }) + diamond(-1.02f, .40f, .095f, .036f, List(4) { 0x1E1F24 }), foot = .14f, sides = 0x2BB6DC to 0xF0483E), .92f, 1.9f)

            "snes" -> console(m, 2.0f, 1.15f, .74f, 1.10f, .46f) { k, z ->
                k.slab(1.96f, 1.12f, 0f, .12f, 0x7C7A86); k.slab(2.0f, 1.15f, .09f, .56f, SNES, r = .10f, bevel = .05f)
                k.open(1.60f, .74f, .54f, .74f, shade(SNES, 1.04f), w + .05f, d + .05f, z, z = z, r = .09f, bevel = .05f)
                for (x in listOf(-.47f, .47f)) { k.slab(.44f, .17f, .54f, .635f, 0x5A3FA6, x, .42f, .035f, .025f); k.front(.44f, .24f, x, .28f, .575f, shade(SNES, .93f), .03f, .05f); k.port(.32f, .13f, x, .28f, .60f, 0x3A3942) }
                k.slab(.32f, .15f, .54f, .585f, 0x9C9AA8, 0f, .42f, .03f, .015f); k.led(-.86f, .24f, .575f, 0x5E1A1A, 0xFF4636)
            }
            "nes" -> console(m, 2.15f, 1.10f, .74f, .98f, .36f) { k, z ->
                k.slab(2.05f, 1.02f, 0f, .06f, 0x3A383E); k.slab(2.15f, 1.10f, .05f, .38f, 0x75727A, r = .02f); k.slab(2.17f, 1.12f, .385f, .62f, NES, r = .02f)
                k.open(1.34f, .52f, .60f, .74f, shade(NES, .97f), w + .05f, d + .05f, z, z = z, r = .03f)
                k.front(.27f, .565f, .72f, .335f, .56f, 0x1B1A1D, .010f, .004f); k.slab(.27f, 1.10f, .60f, .628f, 0x1B1A1D, .72f, 0f, .004f, .004f)
                for (i in 0..5) k.slab(.42f, .022f, .61f, .640f, shade(NES, .82f), .70f, -.42f + i * .06f, .01f, .006f)
                for (x in listOf(-.80f, -.55f)) { k.front(.20f, .10f, x, .20f, .55f, 0x8C8991, .03f, .015f) }
                k.led(-.98f, .20f, .55f, 0x561818, 0xFF3A2E, .035f, .035f); for (x in listOf(.655f, .785f)) k.front(.085f, .19f, x, .19f, .57f, 0x3C3B41, .012f, .02f)
                k.front(1.30f, .012f, -.28f, .60f, .56f, shade(NES, .7f), .004f, .004f)
            }
            "n64" -> console(m, 2.35f, 1.20f, .72f, 1.08f, .46f) { k, z ->
                for (x in listOf(-.92f, .92f)) k.slab(.42f, 1.20f, 0f, .34f, N64, x, .02f, .16f, .05f)
                k.slab(2.2f, 1.04f, .10f, .50f, shade(N64, 1.10f), r = .26f, bevel = .08f)
                k.open(1.66f, .66f, .48f, .72f, shade(N64, 1.18f), w + .05f, d + .05f, z, z = z, r = .24f, bevel = .10f)
                for (x in listOf(-.74f, .74f)) k.slab(.17f, .13f, .48f, .56f, shade(N64, .8f), x, .30f, .05f, .02f)
                k.slab(.52f, .22f, .48f, .525f, shade(N64, .92f), 0f, .36f, .03f, .012f)
                for (x in listOf(-.72f, -.40f, .40f, .72f)) { k.knob(.105f, x, .235f, if (abs(x) > .5f) .60f else .515f, 0xB9BAC0, .02f); k.front(.13f, .085f, x, .235f, if (abs(x) > .5f) .618f else .533f, 0x1A1A1D, .006f, .03f, Surface.MATTE) }
                k.front(.30f, .20f, 0f, .30f, .515f, 0x1A1A1D, .02f, .05f); k.led(0f, .14f, .515f, 0x4A1414, 0xFF3A2E)
            }
            "megadrive" -> console(m, 2.3f, 1.25f, .60f, 1.06f, .48f) { k, z ->
                k.slab(2.24f, 1.20f, 0f, .10f, 0x0E0E10); k.slab(2.3f, 1.25f, .08f, .44f, INK, r = .09f, bevel = .05f)
                k.open(1.62f, .92f, .42f, .54f, shade(INK, 1.15f), w + .05f, d + .05f, z, z = z, r = .45f, bevel = .04f)
                k.open(1.42f, .56f, .52f, .60f, shade(INK, .85f), w + .05f, d + .05f, z, z = z, r = .26f, bevel = .03f)
                k.slab(.86f, .035f, .53f, .552f, 0xC2283A, 0f, .30f, .015f, .006f)
                k.slab(.12f, .30f, .43f, .47f, 0x0E0E10, -.98f, .26f, .02f, .01f); k.slab(.08f, .11f, .45f, .50f, 0xE8E8EA, -.98f, .20f, .02f, .01f)
                k.slab(.13f, .13f, .43f, .49f, 0x3A6FD0, .98f, .36f, .03f, .015f)
                for (x in listOf(-.42f, -.02f)) k.port(.28f, .12f, x, .24f, .625f, 0x2C2C31); k.led(.82f, .26f, .625f, 0x4A1414, 0xFF3A2E)
            }
            "mastersystem" -> console(m, 2.4f, 1.10f, .54f, 1.10f, .50f) { k, z ->
                k.slab(2.4f, 1.10f, 0f, .40f, INK, r = .03f, bevel = .04f)
                k.open(1.30f, .52f, .38f, .54f, shade(INK, 1.2f), w + .05f, d + .05f, z, z = z, r = .04f)
                k.slab(.92f, .30f, .39f, .425f, 0xC42A2E, .34f, .34f, .01f, .008f)
                for (x in listOf(.08f, .34f)) k.slab(.15f, .10f, .42f, .455f, INK, x, .36f, .02f, .01f)
                k.slab(.06f, .30f, .39f, .425f, 0xB9BABF, -.20f, .34f, .01f, .006f)
                for (x in listOf(-.78f, -.44f)) k.port(.27f, .12f, x, .20f, .55f, 0x2C2C31); k.led(.62f, .24f, .55f, 0x4A1414, 0xFF3A2E)
            }
            "pcengine" -> console(m, 1.5f, 1.35f, .52f, 1.42f, .62f) { k, z ->
                k.slab(1.5f, 1.35f, 0f, .40f, WHITE, r = .05f, bevel = .04f)
                k.open(.92f, .60f, .38f, .52f, shade(WHITE, .97f), w + .04f, d + .05f, z, z = z, r = .05f)
                k.slab(.62f, .22f, .39f, .425f, shade(WHITE, .90f), 0f, .44f, .02f, .01f); k.slab(.12f, .08f, .42f, .46f, 0xE0662C, -.18f, .44f, .02f, .01f)
                k.front(.30f, .16f, -.46f, .21f, .675f, 0x2C8A58, .012f, .02f); k.knob(.06f, -.46f, .21f, .685f, 0x1A1A1D, .012f)
                for (i in 0..5) k.front(.30f, .014f, .42f, .12f + i * .034f, .675f, shade(WHITE, .78f), .006f, .006f)
                k.led(0f, .21f, .675f, 0x5E1A1A, 0xFF4636)
            }
            "atari2600" -> console(m, 2.3f, 1.25f, .58f, 1.08f, .42f) { k, z ->
                k.slab(2.3f, 1.25f, 0f, .42f, 0x1D1B1A, r = .03f, bevel = .03f)
                for (i in 0..7) k.slab(2.2f, .030f, .41f, .452f, 0x2A2725, 0f, .08f + i * .066f, .01f, .01f)
                k.open(1.9f, .44f, .41f, .58f, 0x191716, w + .05f, d + .05f, z, z = z, r = .03f)
                k.front(2.24f, .30f, 0f, .21f, .625f, 0x7E4B26, .018f, .015f)
                for (i in 0..5) k.front(2.22f, .008f, 0f, .10f + i * .045f, .641f, shade(0x7E4B26, if (i % 2 == 0) .72f else .84f), .003f, .003f)
                for (x in listOf(-.84f, -.70f, .70f, .84f)) { k.slab(.05f, .09f, .57f, .592f, 0x3A3735, x, z + .05f, .01f, .005f); k.slab(.028f, .028f, .585f, .67f, 0xD5D3CE, x, z + .03f, .012f, .008f) }
                k.slab(1.7f, .018f, .578f, .590f, 0xD9782C, 0f, z + .19f, .006f, .003f)
            }
            "ps2" -> drawer(m, 2.3f, 1.30f, .60f, 1.08f, .455f, 1.12f) { k ->
                k.slab(2.2f, 1.22f, 0f, .28f, 0x0F1013); k.slab(2.3f, 1.30f, .24f, .60f, 0x1A1B21, bevel = .03f)
                for (i in 0..8) k.slab(.012f, 1.1f, .598f, .604f, 0x2A2C34, -1.04f + i * .035f, 0f, .004f, .002f)
                for (i in 0..1) k.front(2.2f, .014f, 0f, .30f + i * .05f, .65f, 0x2C2E36, .008f, .005f); k.front(2.2f, .014f, 0f, .535f, .65f, 0x2C2E36, .008f, .005f)
                k.front(1.34f, .085f, 0f, .455f, .65f, 0x050506, .004f, .01f, Surface.MATTE)
                k.front(.44f, .085f, -.92f, .455f, .65f, 0x24262E, .010f, .01f); k.front(.20f, .085f, .92f, .455f, .65f, 0x24262E, .010f, .01f)
                for (x in listOf(-.72f, -.32f)) k.front(.32f, .05f, x, .17f, .61f, 0x050506, .006f, .01f, Surface.MATTE); for (x in listOf(-.72f, -.32f)) k.port(.26f, .07f, x, .085f, .61f, 0x26272E)
                for (x in listOf(.62f, .78f)) k.port(.10f, .05f, x, .14f, .61f, 0x3466C0)
                k.led(.92f, .455f, .66f, 0x4A1414, 0x4CFF7A)
                // The tray, with the round bed a disc lies in.
                k.add(Shaper().tray(around(1.32f, 1.24f, .05f, 64), Outline.circle(.615f, 64), .415f, .452f, .008f).turned(UP), 0x2B2D36, to = k.lid)
                k.plate(.62f, 0f, 0f, .412f, .425f, 0x17181D, .003f, to = k.lid); k.plate(.075f, 0f, 0f, .42f, .462f, 0x3A3D48, .006f, to = k.lid)
                k.front(1.33f, .080f, 0f, .455f, .625f, 0x20222A, .035f, .01f, to = k.lid)
            }
            "wii" -> drawer(m, 2.1f, 1.30f, .50f, 1.16f, .30f, 1.02f) { k ->
                k.slab(1.96f, 1.18f, 0f, .06f, 0xA9ACB2); k.slab(2.1f, 1.30f, .05f, .50f, WHITE, r = .07f, bevel = .05f)
                k.front(1.36f, .10f, 0f, .30f, .65f, 0x9FC4D8, .010f, .04f, Surface.MATTE); k.front(1.36f, .10f, 0f, .30f, .653f, 0x46C2FF, .012f, .04f, Surface.MATTE, k.lit)
                k.front(1.27f, .034f, 0f, .30f, .664f, 0x0A0C10, .006f, .015f, Surface.MATTE)
                for (x in listOf(-.86f, .86f)) k.front(.13f, .065f, x, .34f, .65f, shade(WHITE, .84f), .016f, .02f); k.front(.55f, .10f, 0f, .14f, .65f, shade(WHITE, .92f), .008f, .02f)
                k.led(-.86f, .20f, .65f, 0x7A2A2A, 0x4CFF7A)
            }
            "psx" -> tray(m, 2.1f, 1.42f, .52f, 1.10f, .67f, 0xBDBAB6, 0xC6C3BF) { k ->
                k.plate(.12f, -.80f, .40f, .50f, .55f, 0xA9A6A3); k.plate(.075f, -.82f, .14f, .50f, .54f, 0xA9A6A3); k.plate(.12f, .80f, .40f, .50f, .55f, 0xA9A6A3)
                for (x in listOf(-.30f, .34f)) { k.port(.30f, .12f, x, .17f, .71f, 0x8E8B88); k.front(.30f, .05f, x, .32f, .71f, 0x3A393B, .008f, .01f, Surface.MATTE) }
                k.led(-.80f, .30f, .71f, 0x1F4A2C, 0x4CFF7A)
            }
            "dreamcast" -> tray(m, 1.95f, 1.40f, .56f, 1.14f, .67f, 0xEDEDEA, 0xF4F4F1) { k ->
                k.plate(.11f, -.76f, .42f, .54f, .585f, 0xDCDCD8); k.plate(.11f, .76f, .42f, .54f, .585f, 0xDCDCD8)
                for (x in listOf(-.54f, -.18f, .18f, .54f)) k.port(.20f, .15f, x, .22f, .70f, 0xD2D2CE, 0x2A2A2D)
                k.slab(.17f, .07f, .55f, .572f, 0xB4B4B0, 0f, .62f, .03f, .006f); k.led(0f, .46f, .70f, 0x6E4222, 0xFF8A2A, .12f, .04f)
            }
            "gc" -> tray(m, 1.52f, 1.30f, 1.0f, 1.0f, .48f, 0x4D4096, 0x584AA6) { k ->
                k.front(1.12f, .34f, 0f, .32f, .65f, 0x9A9CA6, .02f, .05f); for (x in listOf(-.39f, -.13f, .13f, .39f)) k.knob(.085f, x, .36f, .67f, 0x23232A, .012f); for (x in listOf(-.25f, .25f)) k.front(.30f, .055f, x, .215f, .67f, 0x23232A, .008f, .01f, Surface.MATTE)
                for (x in listOf(-.62f, .62f)) k.plate(.065f, x, .50f, .98f, 1.03f, 0xB9BBC4); k.led(.60f, .82f, .65f, 0x5A3020, 0xFF8A2A)
                k.slab(1.1f, .10f, .70f, .92f, 0x3E3478, 0f, -.70f, .04f, .03f)
            }
            else -> console(m, max(1.6f, w + .5f), 1.1f, .60f, 1.1f, .5f) { k, z -> k.slab(max(1.6f, w + .5f), 1.1f, 0f, .48f, 0x4A4C55, r = .06f, bevel = .04f); k.open(w + .30f, d + .30f, .46f, .60f, 0x5A5C66, w + .05f, d + .05f, z, z = z); k.led(.5f, .2f, .55f, 0x24402E, 0x4CFF7A) }
        }
    }

    private const val SNES = 0xC9C7D0; private const val NES = 0xD3CFC8; private const val N64 = 0x3A3B40; private const val INK = 0x212126; private const val WHITE = 0xEFEEEA

    /** One the media drops into from above. */
    private fun console(m: MediaModel, width: Float, depth: Float, top: Float, scale: Float, sinks: Float, build: (Kit, Float) -> Unit): Deck {
        val k = Kit(); val z = -.14f; build(k, z)
        return Deck(k.parts, k.lit, k.lid, 0f to 0f, top, z, sinks, scale, 1f, 0f, false, width, depth)
    }

    /** One that takes a disc in at its front, on a tray or by itself. [y]: how high, [out]: how far out it begins. */
    private fun drawer(m: MediaModel, width: Float, depth: Float, top: Float, scale: Float, y: Float, out: Float, build: (Kit) -> Unit): Deck {
        val k = Kit(); build(k)
        return Deck(k.parts, k.lit, k.lid, 0f to 0f, y, 0f, 0f, scale, 1f, 0f, true, width, depth, out)
    }

    /** A disc lies down in it and the lid shuts. */
    private fun tray(m: MediaModel, width: Float, depth: Float, top: Float, scale: Float, r: Float, shell: Int, lid: Int, build: (Kit) -> Unit): Deck {
        val k = Kit(); val z = -.02f; val n = 64
        k.slab(width * .95f, depth * .95f, 0f, .06f, shade(shell, .5f))
        // Its round well, cut down from the top.
        val outer = around(width, depth, .08f, n); val hole = Outline.circle(r, n).map { P(it.x, it.y - z) }
        k.add(Shaper().tray(outer, hole, .05f, top, .035f).turned(UP), shell)
        k.plate(r + .002f, 0f, z, .05f, top - .10f, shade(shell, .42f), .004f); k.plate(.085f, 0f, z, top - .10f, top - .045f, shade(shell, .75f), .01f)
        k.hoop(r + .035f, r + .004f, z, top - .004f, top + .010f, shade(shell, .84f))
        k.plate(r - .008f, 0f, z, top - .012f, top + .045f, lid, .03f, to = k.lid); k.hoop(r * .74f, r * .71f, z, top + .043f, top + .050f, shade(lid, .86f), k.lid)
        k.plate(r * .20f, 0f, z, top + .043f, top + .052f, shade(lid, .72f), .004f, to = k.lid)
        build(k)
        return Deck(k.parts, k.lit, k.lid, top to z - r + .02f, top - .038f, z, 0f, scale, 1f, 0f, true, width, depth)
    }

    /** A rounded box's outline with as many points as a circle, in step with it. */
    private fun around(w: Float, d: Float, r: Float, n: Int): List<P> = List(n) {
        val a = it * 2f * PI.toFloat() / n; val c = cos(a); val s = sin(a)
        // Where the ray meets the box, its corners eased.
        val e = 14f; val k = (abs(c / (w / 2)).pow(e) + abs(s / (d / 2)).pow(e)).pow(-1f / e)
        P(c * k, s * k)
    }

    private class Key(val x: Float, val y: Float, val r: Float, val colour: Int)
    private fun diamond(x: Float, y: Float, by: Float, r: Float, c: List<Int>) = listOf(Key(x, y + by, r, c[0]), Key(x + by, y, r, c[1]), Key(x, y - by, r, c[2]), Key(x - by, y, r, c[3]))
    /** A handheld, its front seen: y from its lower edge. */
    private class Hand(val w: Float, val h: Float, val t: Float, val shell: Int, val frame: Int, val sx: Float, val sy: Float, val sw: Float, val sh: Float, val off: Int, val bezel: P, val pad: P?, val padColour: Int,
                       val keys: List<Key>, val pills: List<P> = emptyList(), val foot: Float, val grille: P? = null, val stick: P? = null, val stick2: P? = null, val second: P? = null, val fold: Float = 0f, val sides: Pair<Int, Int>? = null)

    private fun hand(m: MediaModel, cover: Float, a: Hand, scale: Float, grown: Float = 1f): Deck {
        val k = Kit(); val gap = m.depth * grown + .02f; val mw = m.width * grown + .03f; val half = a.t / 2; val cy = a.h / 2
        val shape = Outline.round(a.w, a.h, a.foot, 10, 0f, cy); val z0 = -half * .25f
        // Two shells with the game between them, and what fills the rest.
        k.add(Shaper().solid(shape, z0 + gap / 2, half, .035f), a.shell); k.add(Shaper().solid(shape, -half - gap * .5f, z0 - gap / 2, .035f), shade(a.shell, .9f))
        val side = (a.w - mw) / 2
        if (side > .03f) for (s in listOf(-1f, 1f)) k.add(Shaper().solid(Outline.round(side - .02f, a.h - .05f, min(a.foot, side * .4f), 6, s * (mw + side - .02f) / 2, cy), z0 - gap / 2 - .002f, z0 + gap / 2 + .002f), shade(a.shell, .8f))
        k.add(Shaper().solid(Outline.round(a.w - .12f, a.h * .35f, a.foot * .6f, 6, 0f, a.h * .19f), z0 - gap / 2 - .002f, z0 + gap / 2 + .002f), shade(a.shell, .8f))
        a.sides?.let { (l, r) -> for ((s, c) in listOf(-1f to l, 1f to r)) k.front(.335f, a.h - .01f, s * (a.w / 2 - .17f), cy, half, c, .022f, .15f) }
        val z = half + if (a.sides != null) .022f else 0f
        if (a.fold > 0) { k.front(a.w - .06f, .05f, 0f, a.fold, half, shade(a.shell, .82f), .03f, .02f); k.front(a.w * .5f, .045f, 0f, a.fold, half + .028f, shade(a.shell, .92f), .012f, .02f) }
        k.front(a.bezel.x, a.bezel.y, a.sx, a.sy, half, a.frame, .014f, .035f)
        k.front(a.sw, a.sh, a.sx, a.sy, half + .012f, a.off, .004f, .008f, Surface.PRINT)
        k.lit += Part(screen(a.sw, a.sh, a.sx, a.sy, half + .019f, cover).mesh(), Surface.PRINT, 0xFFFFFF, Picture.FRONT)
        a.second?.let { p -> k.front(.64f, .50f, p.x, p.y, half, a.frame, .012f, .03f); k.front(.56f, .42f, p.x, p.y, half + .010f, a.off, .004f, .008f, Surface.PRINT); k.front(.56f, .42f, p.x, p.y, half + .013f, 0x3E6E9E, .004f, .008f, Surface.MATTE, k.lit) }
        if (a.stick == null) a.pad?.let { p -> val s = .058f; val l = .20f; k.knob(l * .66f, p.x, p.y, z, shade(a.shell, .88f), .004f); k.front(l, s, p.x, p.y, z, a.padColour, .032f, .012f); k.front(s, l, p.x, p.y, z, a.padColour, .032f, .012f) }
        for (p in listOfNotNull(a.stick, a.stick2)) { k.knob(.082f, p.x, p.y, z, 0x15161A, .012f); k.knob(.060f, p.x, p.y, z + .01f, 0x2C2E34, .045f) }
        if (a.stick != null && a.pad != null && a.pad != a.stick) { val p = a.pad; k.front(.17f, .05f, p.x, p.y, z, a.padColour, .025f, .012f); k.front(.05f, .17f, p.x, p.y, z, a.padColour, .025f, .012f) }
        for (b in a.keys) k.knob(b.r, b.x, b.y, z, b.colour, .035f)
        for (p in a.pills) k.front(.11f, .036f, p.x, p.y, z, shade(a.padColour, if (a.padColour and 0xFF < 0x80) 1.6f else .8f), .016f, .018f)
        a.grille?.let { p -> for (i in 0..4) k.front(.022f, .13f, p.x - .10f + i * .048f, p.y + i * .012f, half, shade(a.shell, .55f), .003f, .011f, Surface.MATTE) }
        k.led(a.sx - a.bezel.x / 2 + .045f, a.sy + a.sh * .22f, half + .012f, 0x4A1414, 0xFF4636, .026f, .026f)
        // Its stand: a low block of the shelf's own kind.
        k.slab(a.w * .46f, .34f, 0f, .07f, 0x26231F, 0f, -.02f, .04f, .02f)
        return Deck(k.parts, k.lit, k.lid, 0f to 0f, a.h, z0, if (m.height * grown < .5f && m.width < .5f) .90f else .84f, scale, grown, -10f, false, a.w, .5f)
    }

    /** The middle of the cover, as much as the screen's shape shows. */
    private fun screen(w: Float, h: Float, x: Float, y: Float, z: Float, cover: Float): Shaper {
        val s = Shaper().sheet(Outline.round(w, h, .008f, 4, x, y), z); val shape = w / h
        return if (shape > cover) { val v = cover / shape; s.window(0f, (1 - v) / 2, 1f, (1 + v) / 2) } else { val u = shape / cover; s.window((1 - u) / 2, 0f, (1 + u) / 2, 1f) }
    }
}
