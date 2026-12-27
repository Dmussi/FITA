package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import app.mussi.fita.core.BoxModel
import app.mussi.fita.core.Capy
import app.mussi.fita.core.Surface
import app.mussi.fita.core.Looks
import app.mussi.fita.core.Deck
import app.mussi.fita.core.Draw
import app.mussi.fita.core.Effort
import app.mussi.fita.core.Pace
import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.Lobby
import app.mussi.fita.core.Mesh
import app.mussi.fita.core.Models
import app.mussi.fita.core.Picture
import app.mussi.fita.core.Shaders
import app.mussi.fita.core.Shelf
import app.mussi.fita.core.Spring
import app.mussi.fita.core.Swap
import app.mussi.fita.core.ease
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Draws core's Shelf with OpenGL. Everything here runs on the GL thread
 *  but the touches and the calls named so. */
class ShelfView(context: Context) : GLSurfaceView(context) {
    /** Main thread: the front game or what it is doing changed. */
    var onChange: (index: Int, stage: Shelf.Stage) -> Unit = { _, _ -> }
    /** Main thread: another console is in front. */
    var onSystem: (Int) -> Unit = {}
    /** Main thread: the front console was tapped. */
    var onEnter: () -> Unit = {}
    /** Main thread: a game went into the slot. */
    var onPlay: (Int) -> Unit = {}

    private val painter = Painter()
    @Volatile private var lastTouch = SystemClock.uptimeMillis()

    /** Main thread: how much is drawn may have changed. */
    fun effort() {
        val e = Speed.now(context); Art.edge = e.edge; sized(e)
        act { painter.lookAgain = true; painter.effort = e }
    }
    private fun sized(e: Effort) { if (width > 0 && height > 0) { if (e.scale < 1f) holder.setFixedSize((width * e.scale).roundToInt(), (height * e.scale).roundToInt()) else holder.setSizeFromLayout() } }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); post { sized(Speed.now(context)) } }

    init {
        Art.edge = Speed.now(context).edge
        setEGLContextClientVersion(3)
        setEGLConfigChooser(SmoothConfig())
        preserveEGLContextOnPause = true
        setRenderer(painter)
    }

    /** Main thread. */
    fun systems(list: List<Place>, index: Int) = act { painter.systems(list, index) }
    fun show(games: List<Game>, index: Int) { inLobby = false; act { painter.show(games, index) } }
    fun lobby() { inLobby = true; act { painter.leave() } }
    fun move(by: Int) = act { if (painter.lobbyUp) painter.lobby.move(by) else painter.shelf.move(by) }
    fun go(to: Int) = act { if (painter.lobbyUp) painter.lobby.go(to) else painter.shelf.go(to) }
    fun press() = act { painter.shelf.press() }
    /** Main thread: a game that can't be played now was asked for. */
    var onBarred: (Int) -> Unit = {}
    /** The games that can't be played now, by [Game.id]: they stand there in grey,
     *  and show their colours while their box is open. */
    fun away(ids: Set<String>) = act { painter.away(ids) }
    /** Main thread's own note of which of the two is up. */
    private var inLobby = true
    /** Main thread: a box is open before you, so a swipe turns it round. */
    var open = false
    fun back() = act { painter.shelf.back() }
    /** The open box is turned round. */
    fun flip() = act { painter.shelf.flip() }
    /** A game got something new to show. */
    fun again(i: Int, game: Game) = act { painter.again(i, game) }
    /** Back from a game; the capybara waves hello. */
    fun returned() = act { painter.shelf.returned(); painter.capy.wave() }
    /** The capybara on the shelf: there, or not. */
    fun capy(on: Boolean) = act { painter.capyOn = on }
    /** Another room was chosen, or the hour has changed. */
    fun look() = act { painter.lookAgain = true }
    /** A game became a favorite. */
    fun love() = act { painter.capy.love() }
    /** She was held for a moment. */
    var onCappy: () -> Unit = {}
    /** Where it was drawn last, on this view: middle x, middle y, half its height. */
    @Volatile private var capyAt: FloatArray? = null

    private fun act(what: () -> Unit) {
        lastTouch = SystemClock.uptimeMillis()
        renderMode = RENDERMODE_CONTINUOUSLY
        queueEvent { painter.capy.stir(); what() }
    }

    // ---- Touch: drag to browse, tap to open and play --------------------

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false
    private var speed: VelocityTracker? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val slop = 14 * resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastX = e.x; dragging = false; speed = VelocityTracker.obtain().apply { addMovement(e) } }
            MotionEvent.ACTION_MOVE -> {
                speed?.addMovement(e)
                if (!dragging && abs(e.x - downX) > slop) { dragging = true; lastX = e.x }
                if (dragging) { val by = (lastX - e.x) / (height * .30f); lastX = e.x; act { if (painter.lobbyUp) painter.lobby.drag(by * .6f) else painter.shelf.drag(by) } }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging && open && abs(e.x - downX) > width * .08f) flip()
                else if (dragging) {
                    speed?.computeCurrentVelocity(1000)
                    val throwBy = (-(speed?.xVelocity ?: 0f) / (height * 1.6f)).roundToInt().coerceIn(-12, 12)
                    if (throwBy != 0) move(throwBy)
                } else if (capyAt?.let { abs(e.x - it[0]) < it[2] * .8f && abs(e.y - it[1]) < it[2] * 1.1f } == true) {
                    // A tap pets her, a longer touch is a visit.
                    if (e.eventTime - e.downTime > 420) { act { painter.capy.love() }; onCappy() } else act { painter.capy.poke() }
                } else if (inLobby) {
                    val off = (e.x - width / 2f) / (height * .42f)
                    if (abs(off) < 1f) onEnter() else move(if (off > 0) 1 else -1)
                } else {
                    val off = (e.x - width / 2f) / (height * .30f)
                    if (abs(off) < 1f) press() else act { if (!painter.shelf.move(if (off > 0) (off + .4f).toInt().coerceAtLeast(1) else (off - .4f).toInt().coerceAtMost(-1))) painter.shelf.press() }
                }
                speed?.recycle(); speed = null
            }
            MotionEvent.ACTION_CANCEL -> { speed?.recycle(); speed = null }
        }
        return true
    }

    // ---- Drawing --------------------------------------------------------

    private class Buffers(val vao: Int, val vbo: Int, val ibo: Int, val count: Int)
    private class Dress(val pictures: MutableMap<Picture, Int>, val glow: Int, val colour: FloatArray) { var play = 1f }

    private inner class Program(vertex: String, fragment: String) {
        val id = glCreateProgram()
        private val places = HashMap<String, Int>()
        init {
            for ((kind, text) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
                val s = glCreateShader(kind)
                glShaderSource(s, text); glCompileShader(s)
                val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
                check(ok[0] == GL_TRUE) { "Shader: " + glGetShaderInfoLog(s) }
                glAttachShader(id, s); glDeleteShader(s)
            }
            glLinkProgram(id)
            val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { "Program: " + glGetProgramInfoLog(id) }
        }
        operator fun get(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }
    }

    private inner class Painter : Renderer {
        private var games: List<Game> = emptyList()
        private val shapes = ConcurrentHashMap<Int, Float>()
        private val boxes = ConcurrentHashMap<String, BoxModel>()
        val shelf = Shelf(::box, { Models.media(games[it].system) }, deckOf = { games.getOrNull(it)?.let { g -> decks[g.system.id] } })
        /** The consoles there are models of, read away from the drawing. */
        private val decks = ConcurrentHashMap<String, Deck>()
        private val sought: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val lobby = Lobby()
        val capy = Capy()
        var capyOn = true
        private var capySheet = 0
        private var lookedLate = 0L
        private var capyStage = Shelf.Stage.BROWSING
        var lobbyUp = true; private set
        private var consoles: List<Place> = emptyList()
        private val photos = HashMap<String, Int>()
        /** 0 here, 1 out of sight: the consoles to the left, the boxes to the right. */
        private val swap = Swap()
        /** How sharp the room is: soft behind the games. */
        private val sharp = Spring(1f, 7.5f)
        /** How much of what is drawn next is there. */
        private var veil = 1f
        private var toldSystem = -1
        private var bedroom = 0
        private var roomIs = ""
        /** Pictures are only loaded while drawing: what is asked for before
         *  there is a surface runs with no OpenGL at all, and ends the app. */
        var lookAgain = false
        private var roomLook = Looks.at(18)
        private var theme = Looks.bedroom
        private var softRoom = 0

        /** How much is drawn now, and what the programs were made for. */
        var effort = Speed.now(context)
        private var madeFor: Effort? = null
        private var pace = Pace(1f / 60)
        private val fine by lazy { glGetString(GL_EXTENSIONS)?.contains("texture_filter_anisotropic") == true }

        private lateinit var solid: Program
        private lateinit var room: Program
        private lateinit var shade: Program
        private var quad = 0
        private val buffers = IdentityHashMap<Mesh, Buffers>()
        private val dressed = HashMap<Int, Dress>()
        private val asked: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        private val ready = java.util.concurrent.ConcurrentLinkedQueue<Triple<Int, Int, BoxArt?>>()
        private val opened = java.util.concurrent.ConcurrentLinkedQueue<Triple<Int, Int, InnerArt>>()
        /** The boxes stay out of sight until the first of them have their covers: since when, or 0. */
        private var waiting = 0L
        /** Those with no picture to be had: they are shown as they are. */
        private val bare = HashSet<Int>()
        private val loader = Executors.newFixedThreadPool(2) { Thread(it, "fita-art").apply { priority = 3 } }
        /** Goes up with each new library: late pictures of an old one are dropped. */
        @Volatile private var edition = 0
        private var blank = 0
        private var oldGlow = 0
        private var newGlow = 0
        private var glowOf = -1
        private var glowMix = 1f
        private var tint = FloatArray(3) { .3f }
        private var aspect = 1.5f
        private var last = 0L
        private var clock = 0f
        private var toldIndex = -1
        private var toldStage: Shelf.Stage? = null

        private var away: Set<String> = emptySet()
        /** Those of them on this shelf, and the consoles with no other games. */
        private val greyGames = HashSet<Int>()
        private val greyPlaces = HashSet<Int>()

        fun away(ids: Set<String>) {
            val back = away - ids
            away = ids; grey()
            // Their pictures may have been away too.
            if (back.isNotEmpty()) for (i in games.indices) if (games[i].id in back) { asked -= i; bare -= i }
        }

        private fun grey() {
            greyGames.clear(); greyPlaces.clear()
            if (away.isEmpty()) return
            games.forEachIndexed { i, g -> if (g.id in away) greyGames += i }
            consoles.forEachIndexed { i, p -> if (p.games.isNotEmpty() && p.games.all { it.id in away }) greyPlaces += i }
        }

        private fun box(i: Int): BoxModel {
            val g = games[i]
            val shape = shapes[i]?.let { (it * 40).roundToInt() / 40f }
            return boxes.getOrPut("${g.system.id}:$shape") { Models.box(g.system, shape) }
        }

        fun show(list: List<Game>, index: Int) {
            edition++
            for (d in dressed.values) drop(d)
            dressed.clear(); asked.clear(); ready.clear(); opened.clear(); bare.clear(); shapes.clear()
            glowOf = -1; newGlow = blank; oldGlow = blank
            games = list; grey()
            shelf.onCue = { c -> post { Sounds.play(when (c) { Shelf.Cue.SLOT -> Sounds.Of.SLOT; Shelf.Cue.POWER -> Sounds.Of.POWER; Shelf.Cue.SCREEN -> Sounds.Of.SCREEN; else -> Sounds.Of.DOOR }) } }
            shelf.onInserted = { i -> post { onPlay(i) } }
            shelf.mayPlay = { it !in greyGames }
            shelf.onBarred = { i -> post { onBarred(i) } }
            shelf.show(list.size, index.coerceIn(0, maxOf(0, list.size - 1)))
            toldIndex = -1
            if (lobbyUp) capy.jump() else capy.cross()
            lobbyUp = false
            swap.toGames = true; swap.again(); sharp.target = 0f
            waiting = SystemClock.uptimeMillis()
        }

        fun again(i: Int, game: Game) {
            if (games.getOrNull(i)?.key != game.key) return
            games = games.toMutableList().also { it[i] = game }; asked -= i; bare -= i
        }

        fun systems(list: List<Place>, index: Int) {
            // Collections change their looks: those no longer seen go.
            val gone = (consoles.map { it.look } - list.map { it.look }.toSet()).mapNotNull { photos.remove(it) }.toIntArray()
            if (gone.isNotEmpty()) glDeleteTextures(gone.size, gone, 0)
            consoles = list; grey()
            lobby.show(list.map { Consoles.shape(context, it) }, index.coerceIn(0, maxOf(0, list.size - 1)))
            toldSystem = -1
        }

        fun leave() {
            lobbyUp = true; waiting = 0L
            swap.toGames = false; sharp.target = 1f
            shelf.returned()
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // A new surface may be a new context: nothing old is there.
            photos.clear(); buffers.clear(); dressed.clear(); asked.clear(); ready.clear(); opened.clear(); bare.clear(); glowOf = -1
            madeFor = null; programs()
            pace = Pace(1f / (display?.refreshRate ?: 60f).coerceIn(30f, 240f))
            shade = Program(Shaders.SHADE_VERTEX, Shaders.SHADE_FRAGMENT)
            val id = IntArray(1)
            glGenVertexArrays(1, id, 0); quad = id[0]; glBindVertexArray(quad)
            glGenBuffers(1, id, 0); glBindBuffer(GL_ARRAY_BUFFER, id[0])
            glBufferData(GL_ARRAY_BUFFER, 32, floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)), GL_STATIC_DRAW)
            glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0)
            glBindVertexArray(0)
            blank = texture(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(58, 60, 70)) }, false)
            oldGlow = blank; newGlow = blank
            capySheet = runCatching { context.assets.open("capy.webp").use { texture(BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { if (effort.light) inSampleSize = 2 })!!, true) } }.getOrDefault(blank)
            bedroom = blank; softRoom = blank; roomIs = ""; look()
            glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            last = 0L
        }

        private fun programs() {
            if (madeFor?.light == effort.light) { madeFor = effort; return }
            if (madeFor != null) { glDeleteProgram(solid.id); glDeleteProgram(room.id) }
            madeFor = effort
            fun cut(s: String) = if (effort.light) Shaders.light(s) else s
            solid = Program(Shaders.SOLID_VERTEX, cut(Shaders.SOLID_FRAGMENT))
            room = Program(Shaders.ROOM_VERTEX, cut(Shaders.ROOM_FRAGMENT))
        }

        /** The room the player chose, or the one of this hour. */
        fun look() {
            val now = Look.mark(context); if (now == roomIs) return
            roomIs = now; roomLook = Look.now(context); theme = Look.theme(context)
            for (old in intArrayOf(bedroom, softRoom)) if (old != blank && old != 0) glDeleteTextures(1, intArrayOf(old), 0)
            fun room(soft: Boolean) = runCatching { texture(Look.picture(context, soft), !soft) }.getOrDefault(blank)
            bedroom = room(false); softRoom = room(true)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            glViewport(0, 0, width, height)
            aspect = width / height.toFloat().coerceAtLeast(1f)
            capy.fit(aspect)
        }

        override fun onDrawFrame(gl: GL10?) {
            val now = System.nanoTime()
            val dt = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            shelf.step(dt); lobby.step(dt); swap.step(dt, waiting == 0L); sharp.step(min(dt, .05f))
            clock = (clock + min(dt, .05f)) % 3600f
            capy.step(dt)
            // Once a minute is often enough to look at the clock.
            if (now - lookedLate > 60_000_000_000L || lookedLate == 0L) { lookedLate = now; capy.late = java.time.LocalTime.now().hour.let { it >= 22 || it < 7 }; look() }
            if (shelf.stage != capyStage) {
                capyStage = shelf.stage
                if (capyStage == Shelf.Stage.OPENING) capy.jump() else if (capyStage == Shelf.Stage.INSERTING) capy.cheer()
            }
            if (lookAgain) { lookAgain = false; look() }
            if (madeFor != effort) { programs(); pace.again() }
            // Judged only while things move, and not while covers are still coming in.
            if ((shelf.moving || lobby.moving || !swap.resting) && waiting == 0L) { if (pace.slow(dt) && Speed.less(context)) post { this@ShelfView.effort() }; if (Speed.rate != pace.rate) { Speed.rate = pace.rate; android.util.Log.d("FITA", "${effort.label}: ${pace.rate} fps") } }
            dress()
            glowMix = min(1f, glowMix + dt / .45f)
            tell()
            draw()
            // A shelf left alone stops moving, and stops using the battery.
            if (!shelf.moving && !lobby.moving && !(capyOn && capy.busy) && swap.resting && sharp.resting && glowMix >= 1f && ready.isEmpty() && opened.isEmpty() && waiting == 0L &&
                SystemClock.uptimeMillis() - lastTouch > 20_000) { renderMode = RENDERMODE_WHEN_DIRTY; last = 0L }
        }

        private fun tell() {
            if (lobbyUp) {
                val at = if (consoles.isEmpty()) -1 else lobby.index
                if (at != toldSystem) { toldSystem = at; post { onSystem(at) } }
                return
            }
            toldSystem = -1
            val index = if (games.isEmpty()) -1 else shelf.index
            val stage = shelf.stage
            if (index == toldIndex && stage == toldStage) return
            toldIndex = index; toldStage = stage
            post { onChange(index, stage) }
        }

        // ---- Pictures ---------------------------------------------------

        private fun dress() {
            if (games.isEmpty()) return
            val at = shelf.index
            val id = games[at].system.id
            // One part a frame goes to the graphics chip, long before it is seen.
            decks[id]?.bits?.firstOrNull { it.part.mesh !in buffers }?.let { buffers[it.part.mesh] = upload(it.part.mesh) }
            // Nearest first, so the game in front is never the one waiting.
            for (k in 0..effort.keep) for (i in intArrayOf(at + k, at - k)) if (i in games.indices && asked.add(i)) ask(i)
            // Behind the covers in the queue: nobody opens a box that soon.
            if (sought.add(id)) loader.execute { runCatching { decks[id] = Deck.read(id, context.assets.open("decks/$id.deck").use { it.readBytes() }) } }
            // While the boxes are still out of sight, no frame is too long.
            repeat(if (waiting != 0L) 4 else if (effort.light) 1 else 2) {
                val (made, i, art) = ready.poll() ?: return@repeat
                if (made != edition || i !in asked) return@repeat
                if (art == null) { bare += i; return@repeat }
                art.aspect?.let { shapes[i] = it }
                val mean = Bitmap.createScaledBitmap(art.glow, 1, 1, true).getPixel(0, 0)
                dressed.put(i, Dress(art.pictures.mapValuesTo(HashMap()) { texture(it.value, true) }, texture(art.glow, false),
                    floatArrayOf(Color.red(mean) / 255f, Color.green(mean) / 255f, Color.blue(mean) / 255f)))?.let(::drop)
            }
            // The insides, when no cover is waiting.
            if (ready.isEmpty()) opened.poll()?.let { (made, i, art) ->
                if (made == edition) dressed[i]?.let { d -> d.play = art.play; for ((k, b) in art.pictures) d.pictures.put(k, texture(b, true))?.let { old -> glDeleteTextures(1, intArrayOf(old), 0) } }
            }
            if (waiting != 0L && (SystemClock.uptimeMillis() - waiting > 700 || (at - 2..at + 2).all { it !in games.indices || it in dressed || it in bare })) waiting = 0L
            if (bare.size > 40) bare.removeAll { it !in asked }
            if (glowOf != at) dressed[at]?.let { d ->
                oldGlow = newGlow; newGlow = d.glow; glowOf = at; glowMix = 0f; tint = d.colour
            }
            asked.removeAll { abs(it - at) > effort.keep + if (effort.light) 2 else 4 }
            for (i in dressed.keys.filter { it !in asked && it != glowOf }) dressed.remove(i)?.let(::drop)
        }

        private fun ask(i: Int) {
            val game = games[i]
            val made = edition
            loader.execute {
                if (made != edition || i !in asked) return@execute
                val media = Models.media(game.system)
                val label = media.parts.first { it.picture == Picture.LABEL }.mesh.corners.let { c ->
                    val xs = (c.indices step 8).map { c[it] }
                    val ys = (c.indices step 8).map { c[it + 1] }
                    (xs.max() - xs.min()) to (ys.max() - ys.min())
                }
                val art = runCatching { Art.box(context, game, { a -> Models.box(game.system, a).let { it.width to it.height } }, game.system.size.third / 100f) }.getOrNull()
                ready += Triple(made, i, art)
                if (art != null) loader.execute {
                    if (made == edition && i in asked) runCatching { Art.inner(context, game, art, label, media.round) }.getOrNull()?.let { opened += Triple(made, i, it); requestRender() }
                }
                requestRender()
            }
        }

        private fun texture(b: Bitmap, small: Boolean): Int {
            val id = IntArray(1); glGenTextures(1, id, 0)
            glBindTexture(GL_TEXTURE_2D, id[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (small) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false), 0)
            if (small) {
                glGenerateMipmap(GL_TEXTURE_2D)
                if (fine) glTexParameterf(GL_TEXTURE_2D, 0x84FE, 4f)
            }
            return id[0]
        }

        private fun drop(d: Dress) {
            // The room may still be fading out of this game's colours.
            if (d.glow == oldGlow) { oldGlow = blank }
            if (d.glow == newGlow) { newGlow = blank; glowOf = -1 }
            val ids = (d.pictures.values + d.glow).toIntArray()
            glDeleteTextures(ids.size, ids, 0)
        }

        // ---- One frame --------------------------------------------------

        private fun draw() {
            glDisable(GL_DEPTH_TEST); glDepthMask(true)
            glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            shelf.television = roomLook.id != "own"
            val f = shelf.frame(aspect, if (swap.games == 0f) 1f else Swap.aside(swap.games))
            // A box without its cover yet isn't there yet.
            val seen = f.draws.filter { it.game < 0 || it.game in dressed || it.game in bare }
            val front = if (swap.consoles == 0f) emptyList() else lobby.draws(Swap.aside(swap.consoles))
            val see = f.project * f.view
            val far = see.point(0f, 0f, -1.2f)

            glUseProgram(room.id)
            glActiveTexture(GL_TEXTURE4); glBindTexture(GL_TEXTURE_2D, dressed[shelf.index]?.pictures?.let { it[Picture.PLAY] ?: it[Picture.FRONT] } ?: blank)
            glUniform1i(room["uGame"], 4); glUniform1f(room["uNear"], f.near); glUniform1f(room["uOn"], f.on)
            glUniform1f(room["uShape"], dressed[shelf.index]?.play ?: 1f)
            glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, softRoom)
            glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, bedroom)
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, newGlow)
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, oldGlow)
            glUniform1i(room["uOld"], 0); glUniform1i(room["uNew"], 1); glUniform1i(room["uRoom"], 2); glUniform1i(room["uSoft"], 3)
            glUniform1f(room["uBlur"], ease(1f - sharp.value) * (1f - min(1f, f.near * 5f)))
            glUniform1f(room["uMix"], glowMix); glUniform1f(room["uFloor"], far[1] / far[3]); glUniform1f(room["uDim"], 1f - f.dark)
            glUniform1f(room["uAspect"], aspect); glUniform1f(room["uTime"], clock)
            glUniform1f(room["uPainted"], if (roomLook.id == "own") 0f else 1f); glUniform1f(room["uRain"], if (roomLook.rain) theme.falls.toFloat() else 0f); theme.fire.let { f -> if (f == null || roomLook.id == "own") glUniform3f(room["uFire"], 0f, 0f, 0f) else glUniform3f(room["uFire"], f[0] / Looks.WIDE, f[1] / Looks.TALL, 1f) }
            theme.glass.let { glUniform4fv(room["uScreen"], 1, it, 0) }; glUniform2f(room["uLamp"], theme.lamp[0] / Looks.WIDE, theme.lamp[1] / Looks.TALL); glUniform4fv(room["uPaneA"], 1, theme.pane(0), 0); glUniform4fv(room["uPaneB"], 1, theme.pane(1), 0)
            glBindVertexArray(quad); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

            glUseProgram(solid.id)
            glUniformMatrix4fv(solid["uView"], 1, false, see.m, 0)
            glUniform3f(solid["uEye"], f.eye[0], f.eye[1], f.eye[2])
            glUniform3f(solid["uGlow"], tint[0], tint[1], tint[2])
            roomLook.air.let { (r, g, b) -> glUniform3f(solid["uAir"], r * theme.light[0], g * theme.light[1], b * theme.light[2]) }
            glUniform1i(solid["uPicture"], 0); glUniform1f(solid["uEdge"], Models.EDGE)
            glEnable(GL_DEPTH_TEST)
            // The reflection: its depth first, so nothing shows through a shut box.
            glUniform1f(solid["uMirror"], -1f)
            if (!effort.light) {
                glColorMask(false, false, false, false); glDepthFunc(GL_LESS)
                for (d in seen) part(d, 1f)
                glColorMask(true, true, true, true)
            }
            glDepthFunc(GL_LEQUAL)
            veil = ease(swap.games)
            if (!effort.light) for (d in seen) part(d, 1f - f.dark)
            veil = 1f
            val him = if (capyOn) capy.draws(1f - f.dark) else emptyList()
            him.getOrNull(1)?.let { part(it, 1f, capySheet) }
            glClear(GL_DEPTH_BUFFER_BIT)
            // The varnish over it lets a little of the reflection through.
            glDepthFunc(GL_LESS)
            glUniform1f(solid["uMirror"], 1f)
            part(f.board, 1f - f.dark)

            glDisable(GL_DEPTH_TEST)
            glUseProgram(shade.id)
            glUniformMatrix4fv(shade["uView"], 1, false, see.m, 0)
            glBindVertexArray(quad)
            for (s in f.shades) {
                val a = s.turn * PI.toFloat() / 180f
                glUniform4f(shade["uBox"], s.x, s.z, s.w, s.d)
                glUniform3f(shade["uTurn"], cos(a), sin(a), s.strength * ease(swap.games))
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            }

            glEnable(GL_DEPTH_TEST); glDepthFunc(GL_LESS)
            glUseProgram(solid.id)
            glUniform1f(solid["uMirror"], 1f)
            veil = ease(swap.games)
            if (veil < 1f) {
                // Its depth first, so a fading box doesn't show its own inside.
                glColorMask(false, false, false, false)
                for (d in seen) if (d.part.surface != Surface.CLEAR) part(d, 1f)
                glColorMask(true, true, true, true); glDepthFunc(GL_LEQUAL)
            }
            for (d in seen) part(d, 1f - f.dark)
            glDepthFunc(GL_LESS)
            for (d in f.slot) part(d, 1f - f.dark)
            glDisable(GL_DEPTH_TEST)
            veil = ease(swap.consoles)
            for (d in front) photo(d)
            veil = 1f
            // In front of the consoles, behind a box that has come forward.
            glEnable(GL_DEPTH_TEST)
            for (d in him) part(d, 1f, capySheet)
            glDisable(GL_DEPTH_TEST)
            capyAt = if (!capyOn) null else capy.middle().let { (x, y, z) ->
                val p = see.point(x, y, z); val top = see.point(x, y + Capy.TALL / 2, z)
                floatArrayOf((p[0] / p[3] + 1) / 2 * width, (1 - p[1] / p[3]) / 2 * height, (top[1] / top[3] - p[1] / p[3]) / 2 * height)
            }
            glBindVertexArray(0)
        }

        /** A cartridge's own face, one for all of its system's games. */
        private fun cart(system: GameSystem): Int = photos.getOrPut("cart:" + system.id) {
            runCatching { context.assets.open("carts/${system.id}.webp").use { texture(BitmapFactory.decodeStream(it)!!, true) } }.getOrDefault(blank)
        }

        /** A console: its picture is loaded the first time it is seen. */
        private fun photo(d: Draw) {
            val place = consoles[d.game]
            part(d, 1f, photos.getOrPut(place.look) { texture(Consoles.picture(context, place), true) }, if (d.game in greyPlaces) 1f else 0f)
        }

        private fun greyness(game: Int) = if (game !in greyGames) 0f else if (game == shelf.index) 1f - ease(shelf.opened) else 1f

        private fun part(d: Draw, light: Float, wear: Int = 0, grey: Float = greyness(d.game)) {
            val c = if (d.part.surface == Surface.WOOD) Look.wood else d.part.colour
            val picture = d.part.picture != Picture.NONE
            glUniformMatrix4fv(solid["uAt"], 1, false, d.at.m, 0)
            glUniform3f(solid["uColour"], (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
            glUniform1f(solid["uAlpha"], d.alpha * veil); glUniform1f(solid["uLight"], d.light * light)
            glUniform1i(solid["uSurface"], d.part.surface.id); glUniform1i(solid["uHasPicture"], if (picture) 1 else 0); glUniform1f(solid["uAway"], grey)
            if (picture) glBindTexture(GL_TEXTURE_2D, if (wear != 0) wear else if (d.part.picture == Picture.SHELL) dressed[d.game]?.pictures?.get(Picture.SHELL) ?: cart(games[d.game].system) else dressed[d.game]?.pictures?.let { it[d.part.picture] ?: if (d.part.picture == Picture.PLAY_LOW) it[Picture.PLAY] else null } ?: blank)
            val b = buffers.getOrPut(d.part.mesh) { upload(d.part.mesh) }
            glBindVertexArray(b.vao)
            glDrawElements(GL_TRIANGLES, b.count, GL_UNSIGNED_SHORT, 0)
        }

        private fun upload(m: Mesh): Buffers {
            val id = IntArray(1)
            glGenVertexArrays(1, id, 0); val vao = id[0]; glBindVertexArray(vao)
            glGenBuffers(1, id, 0); val vbo = id[0]; glBindBuffer(GL_ARRAY_BUFFER, vbo)
            glBufferData(GL_ARRAY_BUFFER, m.corners.size * 4, floats(m.corners), GL_STATIC_DRAW)
            glGenBuffers(1, id, 0); val ibo = id[0]; glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo)
            val order = ByteBuffer.allocateDirect(m.order.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(m.order).apply { position(0) }
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, m.order.size * 2, order, GL_STATIC_DRAW)
            for ((i, size, at) in listOf(Triple(0, 3, 0), Triple(1, 3, 12), Triple(2, 2, 24))) {
                glEnableVertexAttribArray(i); glVertexAttribPointer(i, size, GL_FLOAT, false, 32, at)
            }
            return Buffers(vao, vbo, ibo, m.order.size)
        }

        private fun floats(f: FloatArray) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(f).apply { position(0) }
    }

    /** Four samples a pixel for clean edges, or what the device has. */
    private class SmoothConfig : EGLConfigChooser {
        override fun chooseConfig(egl: javax.microedition.khronos.egl.EGL10, display: javax.microedition.khronos.egl.EGLDisplay): EGLConfig {
            for (samples in listOf(4, 2, 0)) {
                val want = intArrayOf(0x3040, 0x40, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3025, 24, 0x3032, if (samples > 0) 1 else 0, 0x3031, samples, 0x3038)
                val found = arrayOfNulls<EGLConfig>(1)
                val n = IntArray(1)
                if (egl.eglChooseConfig(display, want, found, 1, n) && n[0] > 0) return found[0]!!
            }
            error("No OpenGL ES 3 screen")
        }
    }

}
