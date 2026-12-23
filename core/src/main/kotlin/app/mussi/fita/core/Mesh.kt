package app.mussi.fita.core

import kotlin.math.*

/** Position, normal and texture place for each corner, eight floats a corner. */
class Mesh(val corners: FloatArray, val order: ShortArray)

data class P(val x: Float, val y: Float)

/** Outlines run anticlockwise, seen from the front. */
object Outline {
    fun round(w: Float, h: Float, r: Float, steps: Int = 6, cx: Float = 0f, cy: Float = 0f): List<P> {
        val rad = min(r, min(w, h) / 2f)
        val out = ArrayList<P>()
        val centres = listOf(P(w / 2 - rad, h / 2 - rad), P(-w / 2 + rad, h / 2 - rad), P(-w / 2 + rad, -h / 2 + rad), P(w / 2 - rad, -h / 2 + rad))
        for ((i, c) in centres.withIndex()) for (k in 0..steps) {
            val a = (i + k / steps.toFloat()) * PI.toFloat() / 2f
            out += P(cx + c.x + cos(a) * rad, cy + c.y + sin(a) * rad)
        }
        return out
    }

    fun circle(r: Float, steps: Int = 64): List<P> = List(steps) {
        val a = it * 2f * PI.toFloat() / steps
        P(cos(a) * r, sin(a) * r)
    }

    /** Rounds a hand-drawn outline's corners. */
    fun soften(points: List<P>, r: Float, steps: Int = 4): List<P> = points.indices.flatMap { i ->
        val p = points[i]
        val a = points[(i + points.size - 1) % points.size]
        val b = points[(i + 1) % points.size]
        val la = hypot(a.x - p.x, a.y - p.y)
        val lb = hypot(b.x - p.x, b.y - p.y)
        val d = min(r, min(la, lb) * .45f)
        val s = P(p.x + (a.x - p.x) / la * d, p.y + (a.y - p.y) / la * d)
        val e = P(p.x + (b.x - p.x) / lb * d, p.y + (b.y - p.y) / lb * d)
        List(steps + 1) { k ->
            val t = k / steps.toFloat()
            val u = 1 - t
            P(u * u * s.x + 2 * u * t * p.x + t * t * e.x, u * u * s.y + 2 * u * t * p.y + t * t * e.y)
        }
    }

    fun inset(points: List<P>, by: Float): List<P> = points.indices.map { i ->
        val p = points[i]
        val n1 = normal(points[(i + points.size - 1) % points.size], p)
        val n2 = normal(p, points[(i + 1) % points.size])
        val nx = n1.x + n2.x
        val ny = n1.y + n2.y
        val k = by * 2f / max(.35f, nx * nx + ny * ny)
        P(p.x - nx * k, p.y - ny * k)
    }

    internal fun normal(a: P, b: P): P {
        val l = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6f)
        return P((b.y - a.y) / l, -(b.x - a.x) / l)
    }
}

/** Builds solid shapes out of outlines. */
class Shaper {
    private val corners = ArrayList<Float>()
    private val order = ArrayList<Short>()

    fun mesh() = Mesh(corners.toFloatArray(), order.toShortArray())

    /** Shows only this part of its picture. */
    fun window(left: Float, top: Float, right: Float, bottom: Float): Shaper {
        for (i in corners.indices step 8) {
            corners[i + 6] = mix(left, right, corners[i + 6])
            corners[i + 7] = mix(top, bottom, corners[i + 7])
        }
        return this
    }

    private fun corner(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float = 0f, v: Float = 0f): Int {
        corners += x; corners += y; corners += z
        corners += nx; corners += ny; corners += nz
        corners += u; corners += v
        return corners.size / 8 - 1
    }

    private fun face(a: Int, b: Int, c: Int) { order += a.toShort(); order += b.toShort(); order += c.toShort() }

    /** A flat sheet at [z], its picture filling the outline's bounds. */
    fun sheet(outline: List<P>, z: Float, front: Boolean = true): Shaper {
        val x0 = outline.minOf { it.x }; val x1 = outline.maxOf { it.x }
        val y0 = outline.minOf { it.y }; val y1 = outline.maxOf { it.y }
        val first = corners.size / 8
        for (p in outline) {
            val u = (p.x - x0) / (x1 - x0)
            corner(p.x, p.y, z, 0f, 0f, if (front) 1f else -1f, if (front) u else 1f - u, (y1 - p.y) / (y1 - y0))
        }
        for ((a, b, c) in triangles(outline)) if (front) face(first + a, first + b, first + c) else face(first + a, first + c, first + b)
        return this
    }

    /** The outline given depth, its edges softened by [bevel]. */
    fun solid(outline: List<P>, back: Float, front: Float, bevel: Float = 0f): Shaper {
        val b = min(bevel, (front - back) / 2.01f)
        val inner = if (b > 0f) Outline.inset(outline, b) else outline
        sheet(inner, front, true)
        sheet(inner, back, false)
        wall(outline, outline, back + b, front - b, 0f, 0f)
        if (b > 0f) {
            wall(outline, inner, front - b, front, .7f, .7f)
            wall(inner, outline, back, back + b, -.7f, -.7f)
        }
        return this
    }

    /** A wall with a hole through it: a tray's sides, a disc. */
    fun ring(outer: List<P>, inner: List<P>, back: Float, front: Float): Shaper {
        require(outer.size == inner.size)
        wall(outer, outer, back, front, 0f, 0f)
        wall(inner, inner, back, front, 0f, 0f, inside = true)
        val x0 = outer.minOf { it.x }; val x1 = outer.maxOf { it.x }
        val y0 = outer.minOf { it.y }; val y1 = outer.maxOf { it.y }
        for ((z, n) in listOf(front to 1f, back to -1f)) {
            val first = corners.size / 8
            for (i in outer.indices) for (p in listOf(outer[i], inner[i]))
                corner(p.x, p.y, z, 0f, 0f, n, (p.x - x0) / (x1 - x0), (y1 - p.y) / (y1 - y0))
            for (i in outer.indices) {
                val a = first + 2 * i
                val c = first + 2 * ((i + 1) % outer.size)
                if (n > 0) { face(a, c, c + 1); face(a, c + 1, a + 1) } else { face(a, c + 1, c); face(a, a + 1, c + 1) }
            }
        }
        return this
    }

    /** A wall with a hole whose outer upper edge is softened: a case's top with an opening in it. */
    fun tray(outer: List<P>, inner: List<P>, back: Float, front: Float, bevel: Float): Shaper {
        require(outer.size == inner.size)
        val top = Outline.inset(outer, bevel)
        wall(outer, outer, back, front - bevel, 0f, 0f)
        wall(outer, top, front - bevel, front, .7f, .7f)
        wall(inner, inner, back, front, 0f, 0f, inside = true)
        val first = corners.size / 8
        for (i in outer.indices) for (p in listOf(top[i], inner[i])) corner(p.x, p.y, front, 0f, 0f, 1f, p.x, p.y)
        for (i in outer.indices) { val a = first + 2 * i; val c = first + 2 * ((i + 1) % outer.size); face(a, c, c + 1); face(a, c + 1, a + 1) }
        return this
    }

    private fun wall(low: List<P>, high: List<P>, z0: Float, z1: Float, tilt0: Float, tilt1: Float, inside: Boolean = false) {
        val n = low.size
        val edges = List(n) { Outline.normal(low[it], low[(it + 1) % n]) }
        val sign = if (inside) -1f else 1f
        for (i in 0 until n) {
            val j = (i + 1) % n
            if (hypot(low[j].x - low[i].x, low[j].y - low[i].y) < 1e-5f) continue
            // Neighbouring edges that nearly agree are one curved surface.
            fun soft(at: P): P {
                val e = edges[i]
                if (at.x * e.x + at.y * e.y < .8f) return e
                val l = hypot(at.x + e.x, at.y + e.y)
                return P((at.x + e.x) / l, (at.y + e.y) / l)
            }
            val na = soft(edges[(i + n - 1) % n])
            val nb = soft(edges[j])
            fun put(p: P, z: Float, m: P, tilt: Float): Int {
                val flat = sqrt(1 - tilt * tilt) * sign
                return corner(p.x, p.y, z, m.x * flat, m.y * flat, tilt)
            }
            val a = put(low[i], z0, na, tilt0)
            val b = put(low[j], z0, nb, tilt0)
            val c = put(high[j], z1, nb, tilt1)
            val d = put(high[i], z1, na, tilt1)
            if (inside) { face(a, c, b); face(a, d, c) } else { face(a, b, c); face(a, c, d) }
        }
    }

    /** Everything so far, moved as one. Shapes added later stay put. */
    fun turned(by: Mat4): Shaper {
        for (i in 0 until corners.size / 8) {
            val o = i * 8
            val p = by.point(corners[o], corners[o + 1], corners[o + 2])
            val m = by.m
            val nx = corners[o + 3]; val ny = corners[o + 4]; val nz = corners[o + 5]
            for (k in 0..2) {
                corners[o + k] = p[k]
                corners[o + 3 + k] = m[k] * nx + m[4 + k] * ny + m[8 + k] * nz
            }
        }
        return this
    }

    companion object {
        /** Cuts an outline, hollows included, into triangles by its ears. */
        internal fun triangles(outline: List<P>): List<Triple<Int, Int, Int>> {
            val left = outline.indices.filter { i ->
                val q = outline[(i + 1) % outline.size]
                hypot(outline[i].x - q.x, outline[i].y - q.y) > 1e-6f
            }.toMutableList()
            val out = ArrayList<Triple<Int, Int, Int>>()
            fun area(a: P, b: P, c: P) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
            var stuck = 0
            var at = 0
            while (left.size > 3 && stuck <= left.size) {
                val i = at % left.size
                val ia = left[(i + left.size - 1) % left.size]
                val ib = left[i]
                val ic = left[(i + 1) % left.size]
                val a = outline[ia]; val b = outline[ib]; val c = outline[ic]
                val ear = area(a, b, c) > -1e-9f && left.none { k ->
                    k != ia && k != ib && k != ic && outline[k].let { p ->
                        area(a, b, p) > 1e-9f && area(b, c, p) > 1e-9f && area(c, a, p) > 1e-9f
                    }
                }
                if (ear) { out += Triple(ia, ib, ic); left.removeAt(i); stuck = 0; at = i + 1 } else { stuck++; at = i + 1 }
            }
            if (left.size == 3) out += Triple(left[0], left[1], left[2])
            return out
        }
    }
}
