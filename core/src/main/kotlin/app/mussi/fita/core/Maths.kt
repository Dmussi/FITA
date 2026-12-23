package app.mussi.fita.core

import kotlin.math.*

/** Column-major 4x4 matrices, the way OpenGL reads them. */
class Mat4(val m: FloatArray = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }) {
    operator fun times(o: Mat4): Mat4 {
        val r = FloatArray(16)
        for (c in 0..3) for (row in 0..3) {
            var sum = 0f
            for (k in 0..3) sum += m[k * 4 + row] * o.m[c * 4 + k]
            r[c * 4 + row] = sum
        }
        return Mat4(r)
    }

    fun point(x: Float, y: Float, z: Float) = floatArrayOf(
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14],
        m[3] * x + m[7] * y + m[11] * z + m[15])

    companion object {
        fun move(x: Float, y: Float, z: Float) = Mat4().also { it.m[12] = x; it.m[13] = y; it.m[14] = z }
        fun scale(x: Float, y: Float = x, z: Float = x) = Mat4().also { it.m[0] = x; it.m[5] = y; it.m[10] = z }
        fun rotX(deg: Float) = Mat4().also { val (s, c) = sc(deg); it.m[5] = c; it.m[6] = s; it.m[9] = -s; it.m[10] = c }
        fun rotY(deg: Float) = Mat4().also { val (s, c) = sc(deg); it.m[0] = c; it.m[2] = -s; it.m[8] = s; it.m[10] = c }
        fun rotZ(deg: Float) = Mat4().also { val (s, c) = sc(deg); it.m[0] = c; it.m[1] = s; it.m[4] = -s; it.m[5] = c }
        private fun sc(deg: Float): Pair<Float, Float> { val a = deg * PI.toFloat() / 180f; return sin(a) to cos(a) }

        fun perspective(fovY: Float, aspect: Float, near: Float, far: Float): Mat4 {
            val f = 1f / tan(fovY * PI.toFloat() / 360f)
            return Mat4(FloatArray(16).also {
                it[0] = f / aspect; it[5] = f
                it[10] = (far + near) / (near - far); it[11] = -1f
                it[14] = 2f * far * near / (near - far)
            })
        }

        fun lookAt(eye: FloatArray, at: FloatArray): Mat4 {
            val f = unit(at[0] - eye[0], at[1] - eye[1], at[2] - eye[2])
            val s = unit(-f[2], 0f, f[0])
            val u = floatArrayOf(s[1] * f[2] - s[2] * f[1], s[2] * f[0] - s[0] * f[2], s[0] * f[1] - s[1] * f[0])
            return Mat4(floatArrayOf(s[0], u[0], -f[0], 0f, s[1], u[1], -f[1], 0f, s[2], u[2], -f[2], 0f, 0f, 0f, 0f, 1f)) *
                move(-eye[0], -eye[1], -eye[2])
        }

        private fun unit(x: Float, y: Float, z: Float): FloatArray {
            val l = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
            return floatArrayOf(x / l, y / l, z / l)
        }
    }
}

fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Smooth start and stop over the part [from]..[to] of a longer movement. */
fun ease(progress: Float, from: Float = 0f, to: Float = 1f): Float {
    val t = ((progress - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

/** A value drawn to its target like a weight on a damped spring: it keeps
 *  its speed when the target changes, so quick presses stay smooth. */
class Spring(var value: Float, private val frequency: Float) {
    var target = value
    var speed = 0f
    val resting get() = abs(target - value) < .0005f && abs(speed) < .001f

    fun step(dt: Float) {
        // The exact answer for critical damping: steady at any frame rate.
        val gap = value - target
        val pull = (speed + frequency * gap) * dt
        val fade = exp(-frequency * dt)
        value = target + (gap + pull) * fade
        speed = (speed - frequency * pull) * fade
        if (resting) { value = target; speed = 0f }
    }
}
