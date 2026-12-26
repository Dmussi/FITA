package app.mussi.fita.core

import kotlin.math.*

/** How light meets a part. The numbers are the shader's. */
enum class Surface(val id: Int) { MATTE(0), PLASTIC(1), PRINT(2), DISC(3), CLEAR(4), WOOD(5), CARD(6), PHOTO(7), INNER(8), SCREEN(9), /** A real console: its corners are shaded beforehand. */ SHELL(10), SHINY(11) }

/** Which of the game's pictures a part wears. */
enum class Picture { NONE, FRONT, SPINE, BACK, TOP, INSIDE, LABEL,
    /** The cartridge's own face, one for all of a system's games. */
    SHELL,
    /** The console's own picture. */
    CONSOLE,
    /** What the television or a handheld's screen shows as the game comes on: its title screen. Below it, on a console with two screens, the other. */
    PLAY, PLAY_LOW }

/** What a part moves with. */
enum class Joint { BODY, LID, TONGUE, EAR_LEFT, EAR_RIGHT }

class Part(val mesh: Mesh, val surface: Surface, val colour: Int, val picture: Picture = Picture.NONE, val joint: Joint = Joint.BODY)

/** The game's cartridge, card or disc, centred on nothing: front towards you. */
class MediaModel(val width: Float, val height: Float, val depth: Float, val parts: List<Part>, val round: Boolean)

/**
 * A game's box, centred on nothing, front towards you, in units of 100 mm.
 * Shapes are our own: plain consoles' proportions with no maker's marks.
 */
class BoxModel(
    val kind: Box, val width: Float, val height: Float, val depth: Float,
    val parts: List<Part>,
    /** Where the media rests when the box is shut. */
    val seat: FloatArray,
    /** A carton that opens at its right side, not its top. */
    val side: Boolean = false,
) {
    /** Where a carton's folding part goes: [lid] and [ears] run 0 shut to 1 open. */
    fun fold(joint: Joint, lid: Float, ears: Float): Mat4 {
        val across = if (side) height else width
        val long = if (side) width else height
        fun about(x: Float, y: Float, z: Float, turn: Mat4) = Mat4.move(x, y, z) * turn * Mat4.move(-x, -y, -z)
        val swing = about(0f, long / 2, -depth / 2, Mat4.rotX(-114f * lid))
        val here = when (joint) {
            Joint.BODY -> return Mat4()
            Joint.LID -> swing
            // Card remembers its crease: the tongue never lies quite flat.
            Joint.TONGUE -> swing * about(0f, long / 2, depth / 2, Mat4.rotX(-58f * lid))
            Joint.EAR_RIGHT -> about(across / 2, long / 2, 0f, Mat4.rotZ(-132f * ears))
            Joint.EAR_LEFT -> about(-across / 2, long / 2, 0f, Mat4.rotZ(126f * ears))
        }
        return if (side) Mat4.rotZ(-90f) * here * Mat4.rotZ(90f) else here
    }
}

object Models {
    /** The unprinted side of the card: greyish, a little warm. */
    private const val BOARD = 0xCFC7B8

    fun box(system: GameSystem, aspect: Float? = null): BoxModel {
        val (w0, h0, d0) = system.size
        val h: Float
        val w: Float
        // A scan says the box's true shape (a wide or a tall release).
        val shape = aspect?.takeIf { it in .5f..1.8f && abs(it / (w0 / h0) - 1f) > .06f } ?: (w0 / h0)
        if (shape > 1.15f) { w = max(w0, h0) / 100f; h = w / shape } else { h = h0 / 100f; w = h * shape }
        val d = d0 / 100f
        return if (system.box == Box.CARTON) carton(w, h, d) else opening(system, w, h, d)
    }

    /** Media a little too big for its case, as a release of another shape can make it, is drawn that much smaller in there. */
    fun snug(w: Float, h: Float, m: MediaModel) = min(1f, min((w - .08f) / m.width, (h - .08f) / m.height))

    private fun opening(system: GameSystem, w: Float, h: Float, d: Float): BoxModel {
        val jewel = system.box == Box.JEWEL
        val r = if (jewel) .012f else .035f
        val t = if (jewel) .012f else .016f
        val rim = if (jewel) .03f else .022f
        val outer = Outline.round(w, h, r)
        val inner = Outline.inset(outer, rim)
        val plastic = if (jewel) Surface.CLEAR else Surface.PLASTIC
        val parts = ArrayList<Part>()
        // The back half: a floor, four walls, and what holds the media.
        parts += Part(Shaper().solid(outer, -d / 2, -d / 2 + t, .004f).mesh(), Surface.PLASTIC, system.shell)
        parts += Part(Shaper().ring(outer, inner, -d / 2 + t, d / 2 - t).mesh(), Surface.PLASTIC, system.shell)
        val m = media(system)
        val floor = -d / 2 + t
        // A Switch case is red once it opens: a lining over the floor, the walls and the lid's inside.
        val within = if (system.id == "switch") 0xD0121B else system.shell
        if (within != system.shell) {
            parts += Part(Shaper().sheet(inner, floor + .002f).ring(inner, Outline.inset(inner, .003f), floor, d / 2 - t - .001f).mesh(), Surface.PLASTIC, within)
            parts += Part(Shaper().sheet(Outline.inset(outer, .006f), d / 2 - t - .002f, front = false).mesh(), Surface.PLASTIC, within, joint = Joint.LID)
        }
        val fits = snug(w, h, m)
        if (m.round) {
            val hollow = Shaper()
            // What holds the disc or cartridge never reaches past the walls.
            val well = min(m.width / 2 * fits + .055f, min(w, h) / 2 - .023f)
            hollow.ring(Outline.circle(well), Outline.circle(min(m.width / 2 * fits + .02f, well - .012f)), floor, floor + .03f)
            hollow.solid(Outline.circle(.075f, 32), floor, floor + .035f, .008f)
            parts += Part(hollow.mesh(), Surface.PLASTIC, shade(within, 1.12f))
        } else {
            val nw = min(m.width * fits + .11f, w - .046f); val nh = min(m.height * fits + .11f, h - .046f)
            val nest = Shaper().ring(Outline.round(nw, nh, .04f),
                Outline.round(min(m.width * fits + .02f, nw - .024f), min(m.height * fits + .02f, nh - .024f), .02f), floor, floor + min(.045f, m.depth))
            parts += Part(nest.mesh(), Surface.PLASTIC, shade(within, 1.12f))
        }
        // The front half turns on the left edge.
        parts += Part(Shaper().solid(outer, d / 2 - t, d / 2, .004f).mesh(), plastic, system.shell, joint = Joint.LID)
        val lip = .012f
        parts += Part(Shaper().sheet(Outline.round(w - lip, h - lip, r), d / 2 + .0015f).mesh(), Surface.PRINT, 0xFFFFFF, Picture.FRONT, Joint.LID)
        parts += Part(Shaper().sheet(Outline.round(w * .9f, h * .92f, .012f), d / 2 - t - .004f, front = false).mesh(), Surface.MATTE, 0xFFFFFF, Picture.INSIDE, Joint.LID)
        for (y in listOf(.36f, -.36f)) parts += Part(Shaper().solid(Outline.round(.05f, .16f, .02f, cx = w * .43f, cy = h * y), d / 2 - t - .022f, d / 2 - t, .004f).mesh(),
            Surface.PLASTIC, shade(within, 1.1f), joint = Joint.LID)
        parts += spine(w, h, d, if (jewel) .008f else .012f)
        parts += Part(Shaper().sheet(Outline.round(w - lip, h - lip, r), -d / 2 - .0015f, front = false).mesh(), Surface.PRINT, 0xFFFFFF, Picture.BACK)
        return BoxModel(system.box, w, h, d, parts, floatArrayOf(0f, 0f, floor + m.depth / 2 + .012f))
    }

    /**
     * A folded card box. It opens at its short end, as they did: a wide one at
     * the side, a tall or square one at the top. The lid is hinged at the back
     * and tucks in at the front with a tongue; two ears fold in under it.
     *
     * Everything that folds is drawn for a box opening upwards, in its closed
     * place, and laid on its side for the others.
     */
    private fun carton(w: Float, h: Float, d: Float): BoxModel {
        val side = w > h * 1.08f
        val across = if (side) h else w
        val long = if (side) w else h
        val lay = if (side) Mat4.rotZ(-90f) else Mat4()
        val up = Mat4.rotX(-90f)
        val t = .009f
        val e = .0015f
        val parts = ArrayList<Part>()
        fun fold(shape: Shaper, joint: Joint, surface: Surface = Surface.CARD, colour: Int = BOARD) { parts += Part(shape.turned(lay).mesh(), surface, colour, Picture.NONE, joint) }

        val outer = Outline.round(across, d, .006f, 2)
        fold(Shaper().ring(outer, Outline.inset(outer, t), -long / 2, long / 2).turned(up), Joint.BODY)
        fold(Shaper().solid(outer, -long / 2, -long / 2 + t).turned(up), Joint.BODY)
        // The inside walls, darker the deeper they go.
        val lip = 2 * t + .001f
        fold(Shaper().sheet(Outline.round(across - lip, long, .001f, 1), -d / 2 + t + e), Joint.BODY, Surface.INNER)
        fold(Shaper().sheet(Outline.round(across - lip, long, .001f, 1), d / 2 - t - e, front = false), Joint.BODY, Surface.INNER)
        fold(Shaper().sheet(Outline.round(d - lip, long, .001f, 1), -across / 2 + t + e).turned(Mat4.rotY(90f)), Joint.BODY, Surface.INNER)
        fold(Shaper().sheet(Outline.round(d - lip, long, .001f, 1), -across / 2 + t + e).turned(Mat4.rotY(-90f)), Joint.BODY, Surface.INNER)

        // Print on every side; the end that opens has it on the lid.
        fun print(shape: Shaper, picture: Picture, joint: Joint = Joint.BODY) { parts += Part(shape.mesh(), Surface.CARD, 0xFFFFFF, picture, joint) }
        print(Shaper().sheet(Outline.round(w, h, .004f, 1), d / 2 + e), Picture.FRONT)
        print(Shaper().sheet(Outline.round(w, h, .004f, 1), -d / 2 - e, front = false), Picture.BACK)
        parts += spine(w, h, d, 0f, Surface.CARD)
        print(Shaper().sheet(Outline.round(d, h, .004f, 1), w / 2 + e + (if (side) t else 0f)).turned(Mat4.rotY(90f)), Picture.SPINE, if (side) Joint.LID else Joint.BODY)
        print(Shaper().sheet(Outline.round(w, d, .004f, 1), h / 2 + e + (if (side) 0f else t)).turned(up), Picture.TOP, if (side) Joint.BODY else Joint.LID)

        fold(Shaper().solid(Outline.round(across - .004f, d, .008f, 2), long / 2, long / 2 + t, .002f).turned(up), Joint.LID)
        // The tongue: a crease's width narrower, its corners cut round.
        val reach = max(.13f, d * .62f)
        val top = long / 2 + t
        val half = across * .485f
        fold(Shaper().solid(Outline.soften(listOf(P(half, top), P(-half, top), P(-half * .985f, top - reach), P(half * .985f, top - reach)), .085f, 8),
            d / 2 - 2.6f * t, d / 2 - 1.7f * t, .002f), Joint.TONGUE)
        // The ears, lying in under the lid, slanted at the front.
        val ear = min(across * .40f, d * 1.15f)
        for (s in listOf(1f, -1f)) {
            val x = across / 2 - t * .5f
            // As seen from above: x across, y towards the back.
            val shape = listOf(P(x, d * .44f), P(x - ear * .86f, d * .36f), P(x - ear, d * .26f), P(x - ear * .92f, -d * .30f), P(x, -d * .44f))
                .let { p -> if (s > 0) p else p.map { P(-it.x, it.y) }.reversed() }
            fold(Shaper().solid(Outline.soften(shape, .035f, 5), long / 2 - 1.2f * t, long / 2 - .3f * t, .002f).turned(up), if (s > 0) Joint.EAR_RIGHT else Joint.EAR_LEFT)
        }
        return BoxModel(Box.CARTON, w, h, d, parts, floatArrayOf(0f, 0f, 0f), side)
    }

    private fun spine(w: Float, h: Float, d: Float, lip: Float, surface: Surface = Surface.PRINT) = Part(
        Shaper().sheet(Outline.round(d - lip, h - lip, .004f, 1), w / 2 + .0015f).turned(Mat4.rotY(-90f)).mesh(),
        surface, 0xFFFFFF, Picture.SPINE)

    /** The shelf's board: thick wood with a rounded front edge. */
    val board: Part by lazy {
        // Drawn as its side, then turned so its length runs across.
        val side = Outline.soften(listOf(P(EDGE, 0f), P(-1.9f, 0f), P(-1.9f, -.17f), P(EDGE, -.17f)), .035f, 5)
        Part(Shaper().solid(side, -9f, 9f).turned(Mat4.rotY(-90f)).mesh(), Surface.WOOD, 0x8A5631)
    }
    /** How far the board comes towards you. */
    const val EDGE = .92f

    // ---- Media ---------------------------------------------------------

    fun media(system: GameSystem): MediaModel = made.getOrPut(system.id) { skinned(system) ?: build(system.media, system.cart) }
    private val made = java.util.concurrent.ConcurrentHashMap<String, MediaModel>()

    /** A cartridge or disc from its picture, at its real size. */
    private fun skinned(system: GameSystem): MediaModel? {
        val skin = Skins[system.id] ?: return null
        val plain = build(system.media, system.cart)
        if (plain.round) return disc(plain.width / 2, system.cart, skin)
        val w = plain.width
        val h = w / skin.aspect
        val d = plain.depth
        fun points(f: FloatArray) = List(f.size / 2) { P(f[it * 2] * w, f[it * 2 + 1] * h) }
        val shape = points(skin.outline)
        // The picture has its own moulded edge, so the solid's stays sharp.
        return MediaModel(w, h, d, listOf(
            Part(Shaper().solid(shape, -d / 2, d / 2).mesh(), Surface.PLASTIC, system.cart),
            Part(Shaper().sheet(shape, d / 2 + .0015f).mesh(), Surface.PLASTIC, 0xFFFFFF, Picture.SHELL),
            Part(Shaper().sheet(points(skin.label), d / 2 + .003f).mesh(), Surface.PRINT, 0xFFFFFF, Picture.LABEL)), false)
    }

    private fun build(kind: Media, c: Int): MediaModel = when (kind) {
        // A step cut from the top right corner tells which way it goes in.
        Media.TALL_CART -> cart(.57f, .65f, .08f, c, listOf(P(.285f, .265f), P(.245f, .265f), P(.245f, .325f), P(-.285f, .325f), P(-.285f, -.325f), P(.285f, -.325f)), .014f,
            label = Outline.round(.43f, .37f, .02f, cy = -.045f), grips = List(4) { Bar(0f, .215f + it * .024f, .40f, .009f) })
        Media.SMALL_CART -> cart(.58f, .35f, .072f, c, listOf(P(.29f, .175f), P(-.29f, .175f), P(-.29f, -.02f), P(-.262f, -.05f), P(-.262f, -.175f), P(.262f, -.175f), P(.262f, -.05f), P(.29f, -.02f)), .018f,
            label = Outline.round(.45f, .21f, .022f, cy = -.02f), grips = listOf(Bar(0f, .137f, .32f, .018f)))
        Media.WIDE_CART -> cart(1.30f, .86f, .19f, c, listOf(P(.65f, .37f), P(.60f, .43f), P(-.60f, .43f), P(-.65f, .37f), P(-.65f, -.43f), P(.65f, -.43f)), .03f,
            label = Outline.round(.82f, .50f, .03f, cy = .10f), grips = List(5) { Bar(-.555f, .22f - it * .1f, .10f, .04f) } + List(5) { Bar(.555f, .22f - it * .1f, .10f, .04f) })
        Media.FRONT_CART -> cart(1.02f, 1.16f, .16f, c, listOf(P(.51f, .58f), P(-.51f, .58f), P(-.51f, -.50f), P(-.46f, -.58f), P(.46f, -.58f), P(.51f, -.50f)), .016f,
            label = Outline.round(.64f, .86f, .014f, cx = .12f, cy = .08f), grips = List(9) { Bar(-.355f, .46f - it * .095f, .20f, .045f) })
        Media.ROUND_CART -> cart(1.16f, .76f, .18f, c, listOf(P(.58f, .20f), P(.44f, .36f), P(.16f, .38f), P(-.16f, .38f), P(-.44f, .36f), P(-.58f, .20f), P(-.58f, -.38f), P(.58f, -.38f)), .12f,
            label = Outline.round(.76f, .47f, .05f, cy = .035f), grips = listOf(Bar(-.49f, -.12f, .03f, .30f), Bar(.49f, -.12f, .03f, .30f)))
        Media.CURVED_CART -> cart(1.20f, .74f, .18f, c, listOf(P(.60f, .20f), P(.52f, .37f), P(-.52f, .37f), P(-.60f, .20f), P(-.56f, -.10f), P(-.56f, -.37f), P(.56f, -.37f), P(.56f, -.10f)), .06f,
            label = Outline.round(.84f, .47f, .06f, cy = .06f), grips = listOf(Bar(-.485f, .06f, .025f, .36f), Bar(.485f, .06f, .025f, .36f)))
        Media.POCKET_CART -> cart(.64f, .62f, .10f, c, listOf(P(.32f, .31f), P(-.32f, .31f), P(-.32f, -.25f), P(-.28f, -.31f), P(.28f, -.31f), P(.32f, -.25f)), .035f,
            label = Outline.round(.50f, .36f, .03f, cy = .02f), grips = List(3) { Bar(0f, .235f + it * .024f, .30f, .010f) })
        Media.CARD -> cart(.33f, .35f, .038f, c, listOf(P(.165f, .175f), P(-.165f, .175f), P(-.165f, -.175f), P(.125f, -.175f), P(.165f, -.135f)), .014f,
            label = Outline.round(.275f, .225f, .012f, cy = .02f), grips = listOf(Bar(0f, .153f, .16f, .010f)))
        Media.SLIM_CARD -> cart(.54f, .85f, .024f, c, listOf(P(.27f, .425f), P(-.27f, .425f), P(-.27f, -.425f), P(.27f, -.425f)), .035f,
            label = Outline.round(.46f, .42f, .015f, cy = .16f), grips = List(3) { Bar(0f, -.14f - it * .05f, .40f, .012f) })
        Media.CHIP -> cart(.215f, .31f, .034f, c, listOf(P(.1075f, .155f), P(-.1075f, .155f), P(-.1075f, -.155f), P(.1075f, -.155f)), .016f,
            label = Outline.round(.178f, .215f, .010f, cy = .025f), grips = listOf(Bar(0f, -.118f, .07f, .014f)))
        Media.DISC -> disc(.60f, c)
        Media.MINI_DISC -> disc(.40f, c)
        Media.UMD -> umd(c)
    }

    private class Bar(val x: Float, val y: Float, val w: Float, val h: Float)

    private fun cart(w: Float, h: Float, d: Float, colour: Int, shape: List<P>, corner: Float, label: List<P>, grips: List<Bar>): MediaModel {
        val soft = Outline.soften(shape, corner)
        val body = Shaper().solid(soft, -d / 2, d / 2, min(min(.014f, d * .22f), corner * .55f)).mesh()
        val raised = Shaper()
        for (g in grips) raised.solid(Outline.round(g.w, g.h, min(g.w, g.h) / 2f, 3, g.x, g.y), d / 2 - .004f, d / 2 + .007f, .003f)
        // The label sits in a shallow frame, so its edge catches the light.
        val frame = Shaper().ring(Outline.inset(label, -.013f), label, d / 2 - .004f, d / 2 + .006f)
        // Gold contacts along the bottom, seen as it goes in.
        val pins = Shaper()
        val n = max(4, (w * 14).toInt())
        for (i in 0 until n) pins.solid(Outline.round(w * .7f / n * .55f, .05f, .002f, 1, (i - (n - 1) / 2f) * w * .7f / n, -h / 2 + .016f), -.004f, .004f)
        return MediaModel(w, h, d, listOf(
            Part(body, Surface.PLASTIC, colour), Part(raised.mesh(), Surface.PLASTIC, shade(colour, .86f)),
            Part(frame.mesh(), Surface.PLASTIC, shade(colour, .93f)), Part(pins.mesh(), Surface.PLASTIC, 0xD6A84A),
            Part(Shaper().sheet(label, d / 2 + .002f).mesh(), Surface.PRINT, 0xFFFFFF, Picture.LABEL)), false)
    }

    private fun disc(r: Float, colour: Int, skin: Skin? = null): MediaModel {
        val d = .012f
        val steps = 96
        return MediaModel(2 * r, 2 * r, d, listOf(
            Part(Shaper().ring(Outline.circle(r, steps), Outline.circle(skin?.let { r * it.hole } ?: .075f, steps), -d / 2, d / 2).mesh(), Surface.DISC, colour),
            // The clear hub and the print around it.
            skin?.let { Part(Shaper().ring(Outline.circle(r, steps), Outline.circle(r * it.hole, steps), d / 2, d / 2 + .001f).mesh(), Surface.PLASTIC, 0xFFFFFF, Picture.SHELL) },
            Part(Shaper().ring(Outline.circle(r * .982f, steps), Outline.circle(r * (skin?.hub ?: .28f), steps), d / 2, d / 2 + .002f).mesh(), Surface.PRINT, 0xFFFFFF, Picture.LABEL)).filterNotNull(), true)
    }

    private fun umd(colour: Int): MediaModel {
        val d = .042f
        val shape = Outline.soften(listOf(P(.325f, .30f), P(.22f, .32f), P(-.22f, .32f), P(-.325f, .30f), P(-.325f, -.10f), P(-.20f, -.32f), P(.20f, -.32f), P(.325f, -.10f)), .06f)
        return MediaModel(.65f, .64f, d, listOf(
            Part(Shaper().solid(shape, -d / 2, d / 2, .01f).mesh(), Surface.PLASTIC, colour),
            Part(Shaper().ring(Outline.circle(.275f), Outline.circle(.25f), d / 2 - .002f, d / 2 + .006f).mesh(), Surface.PLASTIC, shade(colour, .8f)),
            Part(Shaper().sheet(Outline.circle(.25f), d / 2 + .002f).mesh(), Surface.PRINT, 0xFFFFFF, Picture.LABEL)), false)
    }

    fun shade(colour: Int, by: Float): Int {
        fun part(shift: Int) = (((colour shr shift) and 255) * by).toInt().coerceIn(0, 255) shl shift
        return part(16) or part(8) or part(0)
    }
}
