package app.mussi.fita

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.opengl.GLUtils
import app.mussi.fita.core.Mirror
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/** A game's picture as its core drew it, the screen it is shown on, and how FITA's shader is set around it. */
class Scene(val frame: Bitmap, val roomW: Int, val roomH: Int, val around: Map<String, Float>) {
    /** Left, top, width and height of the game on that screen. */
    val game: IntArray = Mirror.fit(frame.width, frame.height, roomW, roomH, around)

    companion object {
        /** When the game gives no picture. */
        fun made(): Bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val p = Paint()
            p.shader = LinearGradient(0f, 0f, 0f, 130f, Color.rgb(56, 120, 216), Color.rgb(168, 224, 248), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 240f, 160f, p); p.shader = null
            fun box(x: Int, y: Int, w: Int, h: Int, colour: Int) { p.color = colour; c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p) }
            for ((x, y) in listOf(28 to 30, 150 to 20, 196 to 56)) { box(x, y + 6, 40, 10, Color.WHITE); box(x + 8, y, 20, 8, Color.WHITE); box(x + 2, y + 14, 36, 3, Color.rgb(200, 224, 240)) }
            for (x in 0 until 240 step 2) { val h = (26 + 16 * kotlin.math.sin(x / 22.0) + 7 * kotlin.math.sin(x / 9.0)).toInt(); box(x, 132 - h, 2, h, Color.rgb(64, 152, 96)) }
            box(0, 130, 240, 4, Color.rgb(120, 216, 88)); box(0, 134, 240, 26, Color.rgb(168, 104, 56))
            for (x in 0 until 240 step 16) for (y in 0..1) box(x + y * 8, 138 + y * 11, 7, 3, Color.rgb(128, 72, 40))
            for (x in listOf(84, 100, 116)) { box(x, 78, 14, 14, Color.rgb(120, 64, 24)); box(x + 1, 79, 12, 12, Color.rgb(240, 176, 64)); box(x + 5, 82, 4, 6, Color.rgb(255, 244, 200)) }
            box(112, 112, 12, 18, Color.rgb(216, 56, 56)); box(114, 106, 9, 8, Color.rgb(248, 200, 152)); box(112, 104, 11, 4, Color.rgb(48, 56, 136)); box(112, 124, 12, 6, Color.rgb(48, 56, 136))
        }
    }
}

/**
 * Draws a game's picture with FITA's own shader, the same code the emulators
 * run, without one of them: what is seen here is what the game will look like,
 * pixel for pixel.
 */
class LookPaint(context: Context) {
    private val context = context.applicationContext
    private val hands = Executors.newSingleThreadExecutor { Thread(it, "fita-looks").apply { isDaemon = true } }
    private var gl: Gl? = null

    /** [job] runs beside the main thread, where pictures can be painted. */
    fun work(job: (paint: (Scene, Map<String, Float>, Int, Int, Int, Int) -> Bitmap) -> Unit) {
        runCatching { hands.execute { runCatching { val g = gl ?: Gl(this.context).also { gl = it }; job(g::paint) }.onFailure { android.util.Log.w("FITA", "A look can't be painted", it) } } }
    }
    fun close() { runCatching { hands.execute { gl?.close(); gl = null } }; hands.shutdown() }

    private class Gl(context: Context) {
        private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val surface: android.opengl.EGLSurface
        private val egl: android.opengl.EGLContext
        private val program: Int
        private val buffer = IntArray(1); private val target = IntArray(1); private val picture = IntArray(1)
        private var targetW = 0; private var targetH = 0
        private var shown: Bitmap? = null

        init {
            val v = IntArray(2); check(EGL14.eglInitialize(display, v, 0, v, 1)) { "No EGL" }
            val some = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, some, 0, 1, n, 0)
            val config = checkNotNull(some[0]) { "No OpenGL ES 3" }
            egl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, egl)) { "No OpenGL here" }
            val code = context.assets.open("mirror/fita-mirror.glsl").use { it.reader().readText() }
            fun part(kind: Int, name: String) = GLES30.glCreateShader(kind).also { s ->
                GLES30.glShaderSource(s, "#version 300 es\n#define $name\n#define PARAMETER_UNIFORM\n$code"); GLES30.glCompileShader(s)
                GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, n, 0); check(n[0] != 0) { "$name: " + GLES30.glGetShaderInfoLog(s) }
            }
            program = GLES30.glCreateProgram()
            GLES30.glAttachShader(program, part(GLES30.GL_VERTEX_SHADER, "VERTEX")); GLES30.glAttachShader(program, part(GLES30.GL_FRAGMENT_SHADER, "FRAGMENT")); GLES30.glLinkProgram(program)
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, n, 0); check(n[0] != 0) { GLES30.glGetProgramInfoLog(program) }
            GLES30.glGenFramebuffers(1, buffer, 0); GLES30.glGenTextures(1, target, 0); GLES30.glGenTextures(1, picture, 0)
        }
        private fun at(name: String) = GLES30.glGetUniformLocation(program, name)
        private fun floats(vararg f: Float) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(f); position(0) }

        /** The part of the screen from [x], [y], as big as [w] and [h]. */
        fun paint(scene: Scene, values: Map<String, Float>, x: Int, y: Int, w: Int, h: Int): Bitmap {
            val g = GLES30.GL_TEXTURE_2D
            if (w != targetW || h != targetH) {
                GLES30.glBindTexture(g, target[0]); GLES30.glTexImage2D(g, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, buffer[0]); GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, g, target[0], 0); targetW = w; targetH = h
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(g, picture[0])
            if (shown !== scene.frame) {
                for ((k, v) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE)) GLES30.glTexParameteri(g, k, v)
                GLUtils.texImage2D(g, 0, scene.frame, 0); shown = scene.frame
            }
            GLES30.glUseProgram(program); GLES30.glViewport(-x, -y, scene.roomW, scene.roomH)
            val fw = scene.frame.width.toFloat(); val fh = scene.frame.height.toFloat()
            GLES30.glUniformMatrix4fv(at("MVPMatrix"), 1, false, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f), 0)
            for (n in listOf("TextureSize", "InputSize", "OrigTextureSize", "OrigInputSize")) GLES30.glUniform2f(at(n), fw, fh)
            GLES30.glUniform2f(at("OutputSize"), scene.roomW.toFloat(), scene.roomH.toFloat())
            GLES30.glUniform1i(at("Texture"), 0); GLES30.glUniform1i(at("OrigTexture"), 0)
            for ((k, v) in USUAL + scene.around + values) GLES30.glUniform1f(at(k), v)
            // The picture's first line is the buffer's: read from below, it is right way up.
            for ((name, size, f) in listOf(Triple("VertexCoord", 4, floats(-1f, -1f, 0f, 1f, 1f, -1f, 0f, 1f, -1f, 1f, 0f, 1f, 1f, 1f, 0f, 1f)), Triple("TexCoord", 2, floats(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)))) {
                val a = GLES30.glGetAttribLocation(program, name); if (a < 0) continue
                GLES30.glEnableVertexAttribArray(a); GLES30.glVertexAttribPointer(a, size, GLES30.GL_FLOAT, false, 0, f)
            }
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            val out = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1); GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, out)
            val e = GLES30.glGetError(); check(e == 0) { "OpenGL says $e" }
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { out.position(0); copyPixelsFromBuffer(out) }
        }
        fun close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, egl); EGL14.eglReleaseThread()
        }
    }

    companion object {
        /** What the shader's settings are when nobody sets them. */
        private val USUAL = mapOf("FM_LINE" to 4f, "FM_SHADE" to .45f, "FM_LIGHT" to .55f, "FM_FADE" to .35f, "FM_BLUR" to 1.4f, "FM_LOOK" to 1f, "FM_GRID" to 0f, "FM_WHOLE" to 0f, "FM_PLACE" to .5f, "FM_SHAPE" to 0f, "FM_COLOR" to 1f, "FM_SHADOWS" to 0f, "FM_WARM" to 0f)
    }
}
