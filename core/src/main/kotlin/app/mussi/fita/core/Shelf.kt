package app.mussi.fita.core

import kotlin.math.*

/** One part to draw: where, whose, how strong. */
class Draw(val part: Part, val at: Mat4, val game: Int, val alpha: Float, val light: Float)

/** A soft shadow on the floor under something. */
class Shade(val x: Float, val z: Float, val w: Float, val d: Float, val turn: Float, val strength: Float)

class Frame(
    val view: Mat4, val project: Mat4, val eye: FloatArray,
    val draws: List<Draw>, val shades: List<Shade>,
    /** The wooden board everything stands on. */
    val board: Draw,
    /** The console's slot, drawn last and with no reflection. */
    val slot: List<Draw>,
    /** 0 to 1: the screen going dark as the game starts. */
    val dark: Float,
)

/**
 * FITA's shelf. Games stand side by side with their spines to you; the one in
 * front turns to face you. Its box opens, the cartridge or disc comes out,
 * and goes into the slot at the foot of the screen.
 *
 * No Android and no OpenGL here: it only says where everything is.
 */
class Shelf(private val modelOf: (Int) -> BoxModel, private val mediaOf: (Int) -> MediaModel) {
    enum class Stage { BROWSING, OPENING, OPEN, CLOSING, INSERTING, INSIDE }

    var count = 0; private set
    var stage = Stage.BROWSING; private set
    /** The game's media is all the way in: start the game. */
    var onInserted: (Int) -> Unit = {}

    private val place = Spring(0f, 13f)
    private var opened = 0f
    private var inserted = 0f
    private var clock = 0f

    val index get() = place.target.roundToInt().coerceIn(0, max(0, count - 1))
    val moving get() = !place.resting || stage !in setOf(Stage.BROWSING, Stage.OPEN, Stage.INSIDE)

    fun show(count: Int, index: Int) {
        this.count = count
        place.value = index.toFloat(); place.target = place.value; place.speed = 0f
        stage = Stage.BROWSING; opened = 0f; inserted = 0f
    }

    fun move(by: Int): Boolean {
        if (stage != Stage.BROWSING || count == 0) return false
        return go(index + by)
    }

    fun go(to: Int): Boolean {
        if (stage != Stage.BROWSING) return false
        val next = to.coerceIn(0, max(0, count - 1))
        if (next == index) return false
        // A far jump starts near its end, so it is quick and still slides.
        if (abs(next - place.value) > 7f) place.value = next - 7f * sign(next - place.value)
        place.target = next.toFloat()
        return true
    }

    /** A finger drags the shelf, [by] games at a time. */
    fun drag(by: Float) {
        if (stage != Stage.BROWSING || count == 0) return
        place.value = (place.value + by).coerceIn(-.35f, count - .65f)
        place.target = place.value.roundToInt().coerceIn(0, count - 1).toFloat()
        place.speed = 0f
    }

    /** The A button: opens the box, then puts the game in. */
    fun press(): Boolean {
        if (count == 0) return false
        when (stage) {
            Stage.BROWSING, Stage.CLOSING -> stage = Stage.OPENING
            Stage.OPENING, Stage.OPEN -> { opened = max(opened, .72f); stage = Stage.INSERTING }
            else -> return false
        }
        return true
    }

    /** The B button. False when there is nothing to put back. */
    fun back(): Boolean {
        when (stage) {
            Stage.OPENING, Stage.OPEN -> stage = Stage.CLOSING
            Stage.INSERTING -> if (inserted < .75f) stage = Stage.CLOSING else return true
            else -> return stage == Stage.CLOSING
        }
        return true
    }

    /** Back from a game: its box is shut and on the shelf again. */
    fun returned() { stage = Stage.BROWSING; opened = 0f; inserted = 0f }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .05f)
        clock += dt
        place.step(dt)
        when (stage) {
            Stage.OPENING -> { opened += dt / 1.25f; if (opened >= 1f) { opened = 1f; stage = Stage.OPEN } }
            Stage.CLOSING -> {
                inserted = max(0f, inserted - dt / .45f)
                if (inserted == 0f) opened -= dt / .8f
                if (opened <= 0f) { opened = 0f; stage = Stage.BROWSING }
            }
            Stage.INSERTING -> {
                opened = min(1f, opened + dt / 1.25f)
                inserted += dt / 1.15f
                if (inserted >= 1f) { inserted = 1f; stage = Stage.INSIDE; onInserted(index) }
            }
            else -> {}
        }
    }

    /** [away] is how far the boxes are from coming in: 0 here, 1 off to the right. */
    fun frame(aspect: Float, away: Float = 0f): Frame {
        val eye = Camera.eye
        val view = Camera.view
        val project = Camera.project(aspect)
        val draws = ArrayList<Draw>()
        val shades = ArrayList<Shade>()
        val slot = ArrayList<Draw>()
        val board = Draw(Models.board, Mat4(), -1, 1f, 1f)
        if (count == 0 || away > .995f) return Frame(view, project, eye, draws, shades, board, slot, 0f)

        val half = ceil(EDGE * aspect / GAP).toInt() + 2
        val centre = place.value.roundToInt()
        val apart = ease(opened, 0f, .4f)
        val room = elbow(place.value)
        for (i in (centre - half)..(centre + half)) {
            if (i !in 0 until count || i == index && opened > 0f) continue
            standing(i, i - place.value, apart, room, away, draws, shades)
        }
        if (opened > 0f) hero(aspect, draws, shades, slot)
        return Frame(view, project, eye, draws, shades, board, slot, ease(inserted, .86f, 1f))
    }

    /** How much more than usual the front box needs: a wide one pushes its neighbours. */
    private fun elbow(at: Float): Float {
        fun half(i: Int) = modelOf(i.coerceIn(0, count - 1)).let { max(0f, it.width * fit(it) / 2f - .66f) }
        val low = floor(at)
        return mix(half(low.toInt()), half(low.toInt() + 1), at - low)
    }

    /** A shut box in its place, [off] games from the front one. */
    private fun standing(i: Int, off: Float, apart: Float, room: Float, away: Float, draws: MutableList<Draw>, shades: MutableList<Shade>) {
        val box = modelOf(i)
        val k = fit(box)
        val aside = ease(min(1f, abs(off)))
        val turn = TURN * aside + (1 - aside) * sin(clock * .9f) * 2.2f
        val x = sign(off) * (min(1f, abs(off)) * FIRST + max(0f, abs(off) - 1f) * GAP) * (1f + .12f * apart) + sign(off) * (apart * .9f + room * aside) +
            away * (6.5f + max(-1f, off) * .8f)
        val z = -.75f * aside - .5f * apart
        val lift = (1 - aside) * .03f
        val at = Mat4.move(x, box.height * k / 2 + lift, z) * Mat4.rotY(turn) * Mat4.scale(k)
        val light = mix(1f, .80f, aside) * mix(1f, .38f, apart)
        for (part in box.parts) if (visibleShut(part)) draws += Draw(part, at, i, 1f, light)
        shades += Shade(x, z, box.width * k, box.depth * k, turn, mix(.62f, .5f, aside))
    }

    private fun visibleShut(part: Part) = part.picture != Picture.INSIDE && part.surface != Surface.INNER && (part.joint == Joint.BODY || part.joint == Joint.LID)

    private fun hero(aspect: Float, draws: MutableList<Draw>, shades: MutableList<Shade>, slot: MutableList<Draw>) {
        val i = index
        val box = modelOf(i)
        val media = mediaOf(i)
        val k = fit(box)
        val come = ease(opened, 0f, .42f)
        val book = box.kind != Box.CARTON
        val side = box.side
        val swing = if (book) ease(opened, .22f, .74f) else ease(opened, .22f, .56f)
        val ears = ease(opened, .40f, .66f)
        val out = if (book) ease(opened, .62f, 1f) else ease(opened, .56f, 1f)
        val big = min((if (book || side) 1.12f else .98f) / media.height, 1.45f / media.width) * (if (media.round) 1.06f else 1f) * (if (side) .92f else 1f)
        val gone = ease(inserted, 0f, .55f)

        // Near enough to fill the screen, far enough for both halves.
        // A side opener shares it with what came out, a little of it in front.
        val pair = box.width * k + media.width * big * .74f
        val wide = if (book) box.width * k * 1.06f else if (side) (pair + .34f) * .5f else box.width * k * .60f
        val near = min(if (book || side) 1.25f else 1.55f, 6.3f - wide / (HALF * aspect) * 1.07f)
        val x = if (book) box.width * k / 2f * swing else if (side) (box.width * k - pair) / 2f * ease(opened, .30f, .85f) else 0f
        // A carton comes out past the shelf's edge, then sinks in front of it
        // as its cartridge rises, so both stay in sight.
        val sunk = .66f - box.height * k / 2
        val rest = box.height * k / 2 + .03f
        val y = if (book) rest + come * .10f else if (side) rest + come * .20f else mix(rest + .10f * come, sunk, ease(opened, .40f, .92f)) - gone * 1.7f
        // Emptied, a case goes back over the shelf; a carton drops away.
        val away = if (book || side) gone * 2.4f else 0f
        val z = near * come - away
        val turn = sin(clock * .9f) * 2.2f * (1 - come) - (if (book) 0f else (if (side) 9f else 16f) * come * (1 - gone))
        val tip = if (book) 0f else if (side) 4f * come else 8f * come
        val light = mix(1f, .30f, gone)
        val body = Mat4.move(x, y, z) * Mat4.rotY(turn) * Mat4.rotX(tip) * Mat4.scale(k)
        val shut = 1f - gone
        val lid = if (book) body * Mat4.move(-box.width / 2, 0f, box.depth / 2) * Mat4.rotY(-173f * swing * shut) * Mat4.move(box.width / 2, 0f, -box.depth / 2)
            else body
        val glass = ArrayList<Draw>()
        for (part in box.parts) {
            val at = if (part.joint == Joint.BODY) body else if (book) lid else body * box.fold(part.joint, swing * shut, ears * shut)
            val d = Draw(part, at, i, 1f, light)
            if (part.surface == Surface.CLEAR) glass += d else draws += d
        }

        // The media: in its seat, held up to you, then down into the slot.
        val seat = body.point(box.seat[0], box.seat[1], box.seat[2])
        val heldX = if (book) x + .02f else if (side) pair / 2f - media.width * big / 2f + .02f else 0f
        val heldY = if (book) y + .06f else if (side) y + .04f else 1.32f
        val heldZ = z + away + if (book) .75f * min(1f, aspect * .6f) else if (side) .42f else .25f
        val drop = ease(inserted, .42f, .96f)
        val over = ease(inserted, 0f, .46f)
        val inZ = 1.9f
        val overY = SLOT + media.height * big * .5f + .50f
        // Out of a carton it slides along the box's own lean, clear of the
        // flaps, and only then comes up to you. A case hands it over at once.
        val small = if (book) k else if (side) min(k, box.height * k * .86f / media.height) else min(k, box.width * k * .86f / media.width)
        val clear = if (book) 0f else ease(opened, .54f, .84f)
        val take = if (book) out else ease(opened, .78f, 1f)
        val path = clear * (if (side) box.width + media.width * small / k + .08f else box.height + media.height * small / k + .06f) / 2f
        val from = if (book) seat else body.point(if (side) path else 0f, if (side) 0f else path, 0f)
        val px = mix(mix(from[0], heldX, take), 0f, over)
        val py = mix(mix(mix(from[1], heldY, take), overY, over), SLOT - media.height * big * .56f, drop)
        val pz = mix(mix(from[2], heldZ, take), inZ, over)
        val size = mix(mix(small, big, take), big, over)
        val sway = sin(clock * 1.3f) * 9f * take * (1 - over)
        val spin = if (media.round) out * 24f * sin(clock * .7f) + inserted * inserted * 540f else 0f
        val hand = Mat4.move(px, py, pz) * Mat4.rotY(mix(turn, sway - (if (book) 10f else 0f), take) * (1 - over)) *
            Mat4.rotX(mix(tip, -4f, take) * (1 - over)) * Mat4.rotZ(-spin) * Mat4.scale(size)
        if (swing > .01f) for (part in media.parts) draws += Draw(part, hand, i, 1f, 1f)
        draws += glass
        if (book) shades += Shade(x, z, box.width * k, box.depth * k, turn, .5f * (1 - .6f * come))
            else shades += Shade(x, z, box.width * k, box.depth * k, turn, .5f * (1 - come))

        if (inserted > 0f) {
            val rise = ease(inserted, .05f, .42f)
            val at = Mat4.move(0f, SLOT - .95f * (1 - rise), inZ)
            for (part in slotFor(media, big)) slot += Draw(part, at, -1, 1f, 1f)
        }
    }

    private var slotKey: Pair<MediaModel, Float>? = null
    private var slotParts: List<Part> = emptyList()

    /** The console's mouth, cut to the media's width. */
    private fun slotFor(media: MediaModel, size: Float): List<Part> {
        if (slotKey?.first === media && slotKey?.second == size) return slotParts
        val w = media.width * size
        val d = max(.05f, media.depth * size)
        slotParts = listOf(
            // In front of the media, so it sinks out of sight behind it.
            Part(Shaper().solid(Outline.round(w + 1.5f, .72f, .16f, 8, cy = -.36f), d / 2 + .06f, d / 2 + .34f, .07f).mesh(), Surface.PLASTIC, 0x2B2E35),
            Part(Shaper().solid(Outline.round(w + 1.5f, .72f, .16f, 8, cy = -.36f), -d / 2 - .34f, -d / 2 - .06f, .07f).mesh(), Surface.PLASTIC, 0x202329),
            Part(Shaper().solid(Outline.round(.10f, .035f, .017f, 6, cx = w / 2 + .45f, cy = -.20f), d / 2 + .33f, d / 2 + .352f, .006f).mesh(), Surface.MATTE, 0x8BE9B4),
        )
        slotKey = media to size
        return slotParts
    }

    /** Boxes keep their true sizes against each other, within reason. */
    private fun fit(box: BoxModel): Float = 1.78f / max(1.42f, max(box.height, box.width * .92f))

    companion object {
        private const val HALF = .24f
        private const val EDGE = 1.75f
        private const val TURN = 57f
        private const val FIRST = 1.62f
        private const val GAP = .74f
        private const val SLOT = .20f
    }
}
