package app.mussi.fita.core

/** How much is drawn. */
enum class Effort(val label: String, /** Boxes with their covers ready on each side. */ val keep: Int, /** A cover's longer side. */ val edge: Int, /** Of the screen's own pixels. */ val scale: Float) {
    FULL("Full", 7, 720, 1f),
    /** No reflections, dust or grain. */
    LIGHT("Light", 5, 560, 1f),
    /** And fewer pixels. */
    LIGHTEST("Lightest", 3, 440, .75f);
    val light get() = this != FULL
}

/** Watches how long frames take while things move, and says when this device needs less to do. */
class Pace(private val every: Float) {
    private val took = FloatArray(MANY)
    private var n = 0
    /** Of the last full look. 0: not yet known. */
    var rate = 0; private set

    /** One frame of [dt] seconds. True: too slow, most of the time. The odd long frame, while a cover comes in, doesn't count. */
    fun slow(dt: Float): Boolean {
        if (dt <= 0f || dt > .4f) return false
        took[n++] = dt
        if (n < MANY) return false
        n = 0; took.sort(); val middle = took[MANY / 2]
        rate = Math.round(1f / middle)
        // A fast screen that isn't kept up with is no reason to draw less: under fifty a second is.
        return middle > maxOf(every * 1.35f, .0205f)
    }
    fun again() { n = 0 }

    private companion object { const val MANY = 100 }
}
