package app.mussi.fita.core

import kotlin.math.abs

/**
 * Tells a picture of a whole cartridge from one of its sticker alone. A whole
 * one goes over all of the cartridge's front, so its label is always right.
 */
object CartFace {
    /**
     * Where the cartridge is in [px] (ARGB, [w] x [h]): left, top, right,
     * bottom, exclusive. Null when the picture is something else, or a
     * cartridge of another shape than [aspect].
     */
    fun whole(px: IntArray, w: Int, h: Int, aspect: Float): IntArray? {
        if (w < 32 || h < 32 || px.size < w * h) return null
        var l = w; var t = h; var r = -1; var b = -1; var solid = 0
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] ushr 24 > 128) {
            solid++
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
        }
        if (r - l < 31 || b - t < 31) return null
        val cw = r - l + 1; val ch = b - t + 1
        if (abs(cw / ch.toFloat() / aspect - 1) > .09f) return null
        // A cartridge has steps and round corners, or plain plastic round its label.
        val clear = 1 - solid / (cw.toFloat() * ch)
        if (clear < .0015f && LabelBox.find(px, w, h) == null) return null
        return intArrayOf(l, t, r + 1, b + 1)
    }

    /** The television's own shape. */
    const val TELEVISION = 141f / 107f
    /** How a picture of [aspect] stands on the television: old games fill it, as they did, wide ones keep their shape. */
    fun onTelevision(aspect: Float): Float = if (aspect in 1f..1.6f) TELEVISION else aspect

    /** A sticker's place on a cartridge's front: left, top, right, bottom, of one. */
    fun sticker(skin: Skin): FloatArray {
        val x = skin.label.filterIndexed { i, _ -> i % 2 == 0 }; val y = skin.label.filterIndexed { i, _ -> i % 2 == 1 }
        return floatArrayOf(x.min() + .5f, .5f - y.max(), x.max() + .5f, .5f - y.min())
    }
}
