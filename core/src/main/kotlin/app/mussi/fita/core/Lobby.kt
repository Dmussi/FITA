package app.mussi.fita.core

import kotlin.math.*

/** Where everything is seen from. */
object Camera {
    val eye = floatArrayOf(0f, 1.22f, 6.3f)
    val view = Mat4.lookAt(eye, floatArrayOf(0f, .80f, 0f))
    fun project(aspect: Float) = Mat4.perspective(27f, aspect, .5f, 30f)
}

/** The first thing FITA shows: the player's consoles on the shelf, one in front. */
class Lobby {
    /** Each console's picture, width over height. */
    private var shapes: List<Float> = emptyList()
    private val place = Spring(0f, 11f)
    private var clock = 0f

    val index get() = place.target.roundToInt().coerceIn(0, max(0, shapes.size - 1))
    val moving get() = !place.resting

    fun show(shapes: List<Float>, index: Int) {
        this.shapes = shapes
        place.value = index.toFloat(); place.target = place.value; place.speed = 0f
    }

    fun move(by: Int): Boolean = go(index + by)

    fun go(to: Int): Boolean {
        val next = to.coerceIn(0, max(0, shapes.size - 1))
        if (next == index) return false
        place.target = next.toFloat()
        return true
    }

    fun drag(by: Float) {
        if (shapes.isEmpty()) return
        place.value = (place.value + by).coerceIn(-.35f, shapes.size - .65f)
        place.target = place.value.roundToInt().coerceIn(0, shapes.size - 1).toFloat()
        place.speed = 0f
    }

    fun step(seconds: Float) {
        val dt = seconds.coerceIn(0f, .05f)
        clock += dt
        place.step(dt)
    }

    /** The consoles, farthest first so their soft edges blend. [away]: 1 is gone, off to the left. */
    fun draws(away: Float, shades: MutableList<Shade>): List<Draw> {
        if (away > .995f) return emptyList()
        return shapes.indices.filter { abs(it - place.value) < 4f }.sortedByDescending { abs(it - place.value) }.map { i ->
            val off = i - place.value
            val aside = ease(min(1f, abs(off)))
            val shape = shapes[i]
            // A tall handheld and a wide console look about the same size.
            val front = min(1.52f, 2.35f / shape)
            val h = front * mix(1f, .60f, aside)
            val x = sign(off) * (min(1f, abs(off)) * 2.02f + max(0f, abs(off) - 1f) * 1.42f) - away * (6.5f - min(1f, off) * .8f)
            val z = mix(.18f, -.95f, aside)
            val lift = (1 - aside) * (.035f + .018f * sin(clock * 1.6f))
            shades += Shade(x, z, h * shape * .78f, .30f, 0f, mix(.62f, .42f, aside))
            Draw(photo, Mat4.move(x, lift, z) * Mat4.scale(h * shape, h, 1f), i, 1f, mix(1.04f, .52f, aside))
        }
    }

    companion object {
        /** A sheet one wide and one high, standing on its lower edge. */
        val photo = Part(Shaper().sheet(listOf(P(.5f, 1f), P(-.5f, 1f), P(-.5f, 0f), P(.5f, 0f)), 0f).mesh(), Surface.PHOTO, 0xFFFFFF, Picture.FRONT)
    }
}
