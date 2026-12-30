package app.mussi.fita

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs

/** What the second screen shows: a console and its games, or one game. */
sealed interface Showing {
    class Console(val place: Place) : Showing
    class OneGame(val game: Game, val played: String = "") : Showing
    data object Nothing : Showing
}

/** Opens FITA's second screen on a dual-screen handheld and says what is on it. */
class SecondScreen(private val main: Activity) : DisplayManager.DisplayListener {
    private val displays = main.getSystemService(DisplayManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = main.getSharedPreferences("fita", Context.MODE_PRIVATE)
    private var watching = false
    private var tried = 0L

    var on: Boolean
        get() = prefs.getBoolean("second", true)
        set(value) { prefs.edit().putBoolean("second", value).apply(); if (value) { tried = 0L; open() } else close() }

    /** Cappy keeps the player company there while a game is on. */
    var cappy: Boolean
        get() = prefs.getBoolean("company", true)
        set(value) = prefs.edit().putBoolean("company", value).apply()

    /** The pictures of a game change by themselves after so many seconds; 0: they don't. */
    var cycle: Int
        get() = SecondView.cycle(main)
        set(value) { prefs.edit().putInt("cycle", value).apply(); SecondView.look() }

    private fun mine(): Int = @Suppress("DEPRECATION") main.windowManager.defaultDisplay.displayId

    /** The handheld's other screen, or null. */
    fun other(): Display? = displays.displays.firstOrNull {
        it.displayId != mine() && it.isValid && it.state != Display.STATE_OFF && it.flags and Display.FLAG_PRIVATE == 0
    }

    /** Whether FITA's page there is a window of the shelf's. GammaOS Nano covers one with its Control Center, and leaves the screen only to an activity. */
    private fun window(d: Display) = d.flags and Display.FLAG_PRESENTATION != 0 && !Nano.here

    /** Up on a screen made for presentations: a window of FITA's own. */
    private var shown: SecondWindow? = null

    fun start() {
        if (!watching) { watching = true; displays.registerDisplayListener(this, handler) }
        alone()
        SecondActivity.keys = { GlassDialog.top?.dispatchKeyEvent(it) ?: main.dispatchKeyEvent(it) }
        // Android gives the buttons to the screen that was touched or opened last. They belong to the shelf, and to what is open over it.
        SecondActivity.focused = { handler.removeCallbacks(home); handler.postDelayed(home, 150) }
        // The shelf can be in front for a moment while an emulator is still coming up.
        if (SecondActivity.aside) { handler.removeCallbacks(again); handler.postDelayed(again, 1200) } else open()
    }
    private val home = Runnable {
        if (watching && Store.front === main && !SecondActivity.beside && !SecondActivity.aside && SecondActivity.up?.hasWindowFocus() == true)
            main.getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.baseIntent?.component?.className == main.javaClass.name }?.moveToFront()
    }
    private val again = Runnable {
        if (watching && Store.front === main) {
            SecondActivity.aside = false; open()
            Record.note("Second screen: " + (if (!on) "off in Settings" else if (shown?.isShowing == true) "shown as a window" else if (SecondActivity.up != null) "shown" else "not shown") + displays.displays.joinToString("") { "; ${it.displayId} ${it.name}, state ${it.state}, flags ${it.flags}" })
            // A display that slept behind another system's game can be late.
            handler.postDelayed({ if (watching && Store.front === main) open() }, 3500)
        }
    }

    /**
     * A game that needs both screens is about to start: nothing of FITA's is
     * over there, or comes back, until the player does. Starting an emulator
     * changes the displays, and that alone used to bring it up again.
     */
    fun aside() { handler.removeCallbacks(again); SecondActivity.aside = true; close() }
    /** The emulator never came up. */
    fun back() { SecondActivity.aside = false }

    /**
     * A game is about to start on the main screen. FITA's own activity takes
     * the second one: Android may freeze an app whose activities are all
     * hidden, and then the guide would stop answering. Call it before the
     * emulator starts, so the emulator is the last to be given the buttons.
     */
    fun beside() {
        val display = other()
        if (!on || display == null) return
        SecondActivity.beside = true
        SecondView.note()
        SecondView.play(cappy)
        SecondActivity.keys = null
        SecondActivity.up?.let { it.hands(); return }
        runCatching {
            main.startActivity(Intent(main, SecondActivity::class.java).putExtra("main", mine())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle())
        }.onSuccess { shown?.let { w -> handler.postDelayed({ if (SecondActivity.beside) { runCatching { w.dismiss() }; if (shown === w) shown = null } }, 450) } }
    }

    /** Back at the shelf, or the emulator never started. */
    fun alone() {
        if (!SecondActivity.beside) return
        SecondActivity.beside = false
        SecondView.play(false)
        val up = SecondActivity.up
        if (other()?.let(::window) == true) {
            up?.finishAndRemoveTask()
            SecondActivity.up = null
            // The buttons go where Android last put a task: the shelf again.
            main.getSystemService(ActivityManager::class.java).appTasks
                .firstOrNull { it.taskInfo?.baseIntent?.component?.className == main.javaClass.name }?.moveToFront()
        } else up?.hands()
    }

    fun stop() {
        if (watching) { watching = false; displays.unregisterDisplayListener(this) }
        SecondActivity.keys = null
    }

    fun open() {
        val display = other() ?: return
        if (SecondActivity.beside || SecondActivity.aside) return
        if (!on || main.isFinishing || shown?.isShowing == true && shown?.display?.displayId == display.displayId) return
        if (SecondActivity.up?.display() == display.displayId) return
        // A presentation is a window of the shelf's own activity: the buttons
        // stay with the shelf. An activity over there would take them.
        if (window(display)) {
            shown?.let { runCatching { it.dismiss() } }
            shown = runCatching { SecondWindow(main, display).apply { show() } }.getOrNull()
            if (shown != null) return
        }
        // Android says a new screen changed many times over: one try is enough.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - tried < 2500) return
        tried = now
        runCatching {
            main.startActivity(Intent(main, SecondActivity::class.java).putExtra("main", mine())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle())
        }
    }

    fun close() {
        shown?.let { runCatching { it.dismiss() } }
        shown = null
        SecondActivity.up?.finishAndRemoveTask()
        main.getSystemService(ActivityManager::class.java).appTasks
            .filter { it.taskInfo?.baseIntent?.component?.className == SecondActivity::class.java.name }.forEach { it.finishAndRemoveTask() }
    }

    override fun onDisplayAdded(id: Int) { handler.postDelayed({ if (watching) open() }, 300) }
    override fun onDisplayChanged(id: Int) { handler.postDelayed({ if (watching) open() }, 300) }
    override fun onDisplayRemoved(id: Int) {}
}

/** The second screen as a window of FITA's. Touch only: it never takes the buttons. */
private class SecondWindow(main: Activity, display: Display) :
    Presentation(main, display, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        }
        setCancelable(false)
        setContentView(SecondView(context))
    }
}

/**
 * The second screen on a handheld whose other screen takes no presentations.
 * Android gives this activity the buttons when it opens, so it has to be able
 * to take them: it passes each one to the shelf. One that refused them would
 * leave Android waiting, and FITA would be said to have stopped responding.
 */
class SecondActivity : Activity() {
    fun display(): Int = @Suppress("DEPRECATION") windowManager.defaultDisplay.displayId

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        at = display()
        getSystemService(DisplayManager::class.java).registerDisplayListener(gone, Handler(Looper.getMainLooper()))
        setContentView(SecondView(this).apply { isFocusableInTouchMode = true; requestFocus() })
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = keys?.invoke(e) ?: super.dispatchKeyEvent(e)
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has && !beside) focused?.invoke() }

    override fun onStart() {
        super.onStart()
        Record.note("The second screen's page is shown on screen ${display()}")
        if (astray()) return
        // It was still opening when a game for both screens began.
        if (aside) { finishAndRemoveTask(); return }
        up = this
        hands()
    }

    /** Android puts it on the main screen, over the game, when the other is gone: it leaves at once. */
    private fun astray(): Boolean {
        if (display() != intent.getIntExtra("main", -1)) return false
        Record.note("The second screen's page was moved over the game, and left")
        window.decorView.visibility = View.INVISIBLE; window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        leave(); return true
    }
    private fun leave() { if (up === this) up = null; if (!isFinishing) finishAndRemoveTask(); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }
    override fun onConfigurationChanged(to: android.content.res.Configuration) { super.onConfigurationChanged(to); astray() }
    /** Before Android gets to move it. */
    private val gone = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayChanged(id: Int) {}
        override fun onDisplayRemoved(id: Int) { if (id == at) { window.decorView.visibility = View.INVISIBLE; leave() } }
    }
    private var at = -1

    /** Beside a game it is touch only: the buttons are the game's. */
    fun hands() {
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (beside) window.addFlags(f) else window.clearFlags(f)
    }

    override fun onDestroy() { Record.note("The second screen's page closed"); getSystemService(DisplayManager::class.java).unregisterDisplayListener(gone); if (up === this) up = null; super.onDestroy() }

    companion object {
        internal var up: SecondActivity? = null
        internal var beside = false
        /** The other screen is the game's. */
        internal var aside = false
        internal var keys: ((KeyEvent) -> Boolean)? = null
        internal var focused: (() -> Unit)? = null
    }
}

/** What is on the second screen, whoever holds it. */
class SecondView(context: Context) : FrameLayout(context) {
    private enum class Page(val title: String, vararg val art: String) {
        BOX("Box", "covers"), SCREEN("Screenshot", "screenshots"), TITLE("Title screen", "titlescreens"), BACK("Back of the box", "backcovers"),
        MEDIA("Cartridge or disc", "physicalmedia"), LOGO("Logo", "marquees"), ART("Fan art", "fanart"), ABOUT("About"), GUIDE("Guide"), TROPHIES("Achievements"), CAPPY("Cappy"), PLAY("Game controls"), DEVICE("Device"),
    }

    private lateinit var room: ImageView
    private lateinit var picture: ImageView
    private lateinit var about: TextView
    private lateinit var scroll: ScrollView
    private lateinit var title: TextView
    private lateinit var line: TextView
    private lateinit var dots: TextView
    /** The guide page: what a tap does. */
    private lateinit var card: LinearLayout
    private lateinit var cardSays: TextView
    private lateinit var cardDoes: TextView
    private var guide: GuideView? = null
    /** Cappy, while a game is on: over everything but the guide. */
    private var cappy: FrameLayout? = null
    private lateinit var trophies: TrophyView
    private lateinit var controls: ControlsView
    private lateinit var stage: FrameLayout
    /** Made when it is first looked at. */
    private var device: DevicePage? = null
    private fun device() { (device ?: DevicePage(context, ::sleep).also { device = it; stage.addView(it, FrameLayout.LayoutParams(-1, -1)) }).show(true) }
    private var loader = Executors.newSingleThreadExecutor()
    private val prefs = context.getSharedPreferences("fita", Context.MODE_PRIVATE)
    @Volatile private var token = 0
    private var page = Page.BOX

    init {
        val dp = { v: Int -> Glass.dp(context, v) }
        page = Page.entries.getOrElse(prefs.getInt("page", 0)) { Page.BOX }
        room = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = .75f }
        dress()
        picture = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        about = Glass.text(context, 16f).apply { setLineSpacing(0f, 1.25f); setPadding(dp(4), dp(4), dp(4), dp(12)) }
        scroll = ScrollView(context).apply { isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(24)); addView(about); visibility = View.GONE }
        title = Glass.text(context, 21f, bold = true).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        line = Glass.text(context, 14f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0); maxLines = 3; setLineSpacing(0f, 1.2f) }
        dots = Glass.text(context, 13f, Glass.MINT).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        trophies = TrophyView(context) { if (it.isNotEmpty()) line.text = it }.apply { visibility = View.GONE }
        cardSays = Glass.text(context, 16f, Glass.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f); setPadding(dp(20), dp(14), dp(20), dp(18)) }
        cardDoes = Glass.text(context, 17f, bold = true).apply { gravity = Gravity.CENTER; background = Glass.pill(context, true); setPadding(dp(26), dp(14), dp(26), dp(14)) }
        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE
            addView(ImageView(context).apply { setImageResource(R.drawable.capy_thinking) }, LinearLayout.LayoutParams(dp(120), dp(120)))
            addView(cardSays); addView(cardDoes, LinearLayout.LayoutParams(-2, -2))
        }
        controls = ControlsView(context).apply { visibility = View.GONE }
        stage = FrameLayout(context).apply { addView(controls, FrameLayout.LayoutParams(-1, -1)); addView(picture, FrameLayout.LayoutParams(-1, -1)); addView(scroll, FrameLayout.LayoutParams(-1, -1)); addView(card, FrameLayout.LayoutParams(-1, -1)); addView(trophies, FrameLayout.LayoutParams(-1, -1)) }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.panel(context, 26).apply { alpha = 175 }
            setPadding(dp(20), dp(18), dp(20), dp(14))
            addView(stage, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
            addView(title); addView(line); addView(dots)
        }
        addView(room, LayoutParams(-1, -1))
        addView(column, LayoutParams(-1, -1).apply { setMargins(dp(12), dp(12), dp(12), dp(12)) })
        @Suppress("DEPRECATION") run { systemUiVisibility = 5894 }
    }

    /** The same room as behind the shelf, out of focus. */
    private fun dress() = room.setImageBitmap(runCatching { Look.picture(context, true) }.getOrNull())

    // Every touch passes here first, so a swipe works over the text too.
    private val swipes by lazy {
        GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            // On the guide's page the page itself is the button.
            override fun onSingleTapUp(e: MotionEvent): Boolean { val c = cappy; if (c != null) (c.getChildAt(0) as CompanyView).touch(e.x, e.y) else if (card.isShown && e.y < title.top) open() else if ((controls.isShown || device?.isShown == true || own?.isShown == true) && e.y < dots.top) Unit else turn(1); return true }
            override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
                if (device?.held != true && own?.held != true && abs(vx) > abs(vy) * 1.3f) turn(if (vx < 0) 1 else -1)
                return true
            }
        })
    }
    /** The game in FITA's own player: it can do more than another app's. */
    private var own: GamePage? = null
    private fun own(g: Game) { (own ?: GamePage(context, ::sleep).also { own = it; stage.addView(it, FrameLayout.LayoutParams(-1, -1)) }).show(g) }

    /** Dark until it is touched, for playing in bed. The game goes on. */
    private var dark: View? = null
    private fun sleep() {
        if (dark != null) return
        dark = View(context).apply { setBackgroundColor(Color.BLACK) }.also { addView(it, LayoutParams(-1, -1)) }
        glow(0f)
    }
    private fun wake() { dark?.let { removeView(it); glow(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }; dark = null }
    private fun glow(to: Float) { (context as? Activity)?.window?.apply { attributes = attributes.apply { screenBrightness = to } } }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        touched?.invoke()
        if (dark != null) { if (e.actionMasked == MotionEvent.ACTION_UP) wake(); return true }
        if (guide != null) return super.dispatchTouchEvent(e)
        swipes.onTouchEvent(e); super.dispatchTouchEvent(e); return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (loader.isShutdown) loader = Executors.newSingleThreadExecutor()
        up = this
        render()
    }

    /** The guide of the game shown, over everything here. */
    private fun open() {
        val game = (showing as? Showing.OneGame)?.game ?: return
        if (guide?.game?.id == game.id) return
        shut()
        reading = game.id
        leave()
        guide = GuideView(context, game) { reading = null; shut(); render() }.also { addView(it, LayoutParams(-1, -1)) }
    }

    private fun shut() { guide?.let { removeView(it); it.end() }; guide = null }

    override fun onDetachedFromWindow() { if (up === this) up = null; leave(); token++; removeCallbacks(cycle); loader.shutdownNow(); super.onDetachedFromWindow() }

    /** She comes in, or goes on with what she was doing. */
    private fun visit(game: Game, dots: String) {
        val on = company?.takeIf { it.first == game.id }?.second ?: app.mussi.fita.core.Company(game.title, PetHome.load(context).wears?.pose).also { company = game.id to it }
        on.late = java.time.LocalTime.now().hour.let { it >= 23 || it < 6 }
        if (cappy != null) return
        val dp = { v: Int -> Glass.dp(context, v) }
        val says = Glass.text(context, 18f, bold = true).apply { gravity = Gravity.CENTER; background = Glass.panel(context, 18); setPadding(dp(20), dp(11), dp(20), dp(11)); alpha = 0f; setLineSpacing(0f, 1.15f) }
        cappy = FrameLayout(context).apply {
            addView(CompanyView(context, on) { l -> if (l != null) says.text = l; says.animate().alpha(if (l == null) 0f else 1f).setDuration(220).start() }, LayoutParams(-1, -1))
            addView(says, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(24), dp(28), dp(24), 0) })
            addView(Glass.text(context, 13f, Glass.MINT).apply { text = dots; gravity = Gravity.CENTER; setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xB0000000.toInt()) }, LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(16) })
        }
        addView(cappy, LayoutParams(-1, -1))
    }
    private fun leave() { cappy?.let { removeView(it) }; cappy = null }

    private fun pages(game: Game) = (if (SecondActivity.beside && wanted) listOf(Page.CAPPY) else emptyList()) + (if (SecondActivity.beside && ControlsView.wanted) listOf(Page.PLAY) else emptyList()) + (if (SecondActivity.beside) listOf(Page.DEVICE) else emptyList()) + Page.entries.filter { p -> p == Page.BOX || p == Page.GUIDE || p == Page.TROPHIES && Trophies.has(game) || p.art.any { it in game.art } || p == Page.ABOUT && (game.about.isNotBlank() || game.facts.isNotBlank()) } + (if (SecondActivity.beside) emptyList() else listOf(Page.DEVICE))

    /** The picture it turned to by itself. What the player chose is there again with the next game. */
    private var turned: Page? = null
    private var turnedFor: String? = null
    private val cycle = Runnable {
        val game = (showing as? Showing.OneGame)?.game ?: return@Runnable
        val all = pictures(game); if (all.size < 2) return@Runnable
        turned = all[(all.indexOf(turned ?: page.takeIf { it in all } ?: Page.BOX) + 1) % all.size]
        render()
    }
    private fun pictures(game: Game) = pages(game).filter { p -> p.art.any { it in game.art } }
    /** Only while the player looks at a picture: a guide, the achievements and Cappy stay. In a game too. */
    private fun wait(game: Game) {
        removeCallbacks(cycle)
        val s = cycle(context)
        if (s > 0 && guide == null && (page.art.isNotEmpty() || page !in pages(game)) && pictures(game).size > 1) postDelayed(cycle, s * 1000L)
    }

    /** While consoles are looked through: the device's page instead of the console. */
    private var aboutDevice = false
    private fun turn(by: Int) {
        if (showing is Showing.Console) { aboutDevice = !aboutDevice; render(); return }
        val game = (showing as? Showing.OneGame)?.game ?: return
        val all = pages(game)
        val at = all.indexOf(if (here && Page.CAPPY in all) Page.CAPPY else turned ?: page).coerceAtLeast(0); turned = null
        val next = all[Math.floorMod(at + by, all.size)]
        here = next == Page.CAPPY
        if (!here) { page = next; prefs.edit().putInt("page", page.ordinal).apply() }
        render()
    }

    private fun render() {
        val mine = ++token
        removeCallbacks(cycle)
        if (!SecondActivity.beside) wake()
        title.visibility = View.VISIBLE
        (showing as? Showing.OneGame)?.game?.id.let { if (it != turnedFor) { turned = null; turnedFor = it } }
        // Another game is in front: its guide isn't this one.
        val open = reading != null && reading == (showing as? Showing.OneGame)?.game?.id
        if (!open) { reading = null; shut() }
        card.visibility = View.GONE; trophies.visibility = View.GONE; controls.show(false); own?.show(null); device?.show(false); line.visibility = View.VISIBLE
        // Under the guide she would only cost the game its speed.
        val with = (showing as? Showing.OneGame)?.game?.takeIf { here && !open && SecondActivity.beside && wanted }
        if (with != null) { trophies.show(null); visit(with, pages(with).joinToString(" ") { if (it == Page.CAPPY) "●" else "○" } + "   Swipe for more"); return }
        leave()
        val cups = (showing as? Showing.OneGame)?.game?.takeIf { page == Page.TROPHIES && Trophies.has(it) }
        if (cups == null) trophies.show(null)
        when (val now = showing) {
            is Showing.Console -> {
                title.text = now.place.name
                line.text = now.place.count
                dots.text = if (aboutDevice) "○ ●   Device" else "● ○"
                if (aboutDevice) { picture.visibility = View.GONE; scroll.visibility = View.GONE; line.visibility = View.GONE; title.visibility = View.GONE; device() }
                else put(mine) { Consoles.picture(context, now.place) }
            }
            is Showing.OneGame -> {
                val g = now.game
                val all = pages(g)
                // The page last looked at, or the box when this game lacks it.
                val at = turned?.takeIf { it in all } ?: if (page in all) page else Page.BOX
                title.text = g.title
                line.text = listOf(if (at == Page.ABOUT || g.facts.isBlank()) g.system.name else g.facts, now.played).filter { it.isNotBlank() }.joinToString("\n")
                dots.text = if (all.size < 2) "" else all.joinToString(" ") { if (it == at) "●" else "○" } + "   " + at.title
                if (at == Page.PLAY) {
                    picture.visibility = View.GONE; scroll.visibility = View.GONE; line.visibility = View.GONE
                    if (Commands.target == Player.PORT) { title.visibility = View.GONE; own(g) } else controls.show(true)
                } else if (at == Page.DEVICE) {
                    picture.visibility = View.GONE; scroll.visibility = View.GONE; line.visibility = View.GONE; title.visibility = View.GONE; device()
                } else if (at == Page.ABOUT) {
                    picture.visibility = View.GONE; scroll.visibility = View.VISIBLE; scroll.scrollTo(0, 0)
                    about.text = listOf(g.facts, g.about).filter { it.isNotBlank() }.joinToString("\n\n")
                } else if (at == Page.TROPHIES) {
                    picture.visibility = View.GONE; scroll.visibility = View.GONE; trophies.visibility = View.VISIBLE
                    trophies.show(g)
                } else if (at == Page.GUIDE) {
                    picture.visibility = View.GONE; scroll.visibility = View.GONE; card.visibility = View.VISIBLE
                    val has = GuideShelf(context, g).any()
                    cardSays.text = if (has) "Your guide is here, where you left it. It works without internet." else "Stuck? Find a walkthrough and keep it here while you play."
                    cardDoes.text = if (has) "Read the Guide" else "Find a Guide"
                } else put(mine) { at.art.firstNotNullOfOrNull { Art.load(context, g.art[it], 900) } ?: Consoles.picture(context, g.system) }
                if (!open) wait(g)
            }
            Showing.Nothing -> { title.text = "FITA"; line.text = ""; dots.text = ""; picture.setImageResource(R.drawable.capybara); picture.visibility = View.VISIBLE; scroll.visibility = View.GONE }
        }
        if (open) open()
    }

    /** Loads off the main thread; quick browsing skips what was passed. */
    private fun put(mine: Int, make: () -> Bitmap?) {
        scroll.visibility = View.GONE; picture.visibility = View.VISIBLE
        runCatching {
            loader.execute {
                if (mine != token) return@execute
                val made = runCatching(make).getOrNull()
                post { if (mine == token) { picture.setImageBitmap(made); picture.alpha = .3f; picture.animate().alpha(1f).setDuration(160).start() } }
            }
        }
    }

    companion object {
        private var up: SecondView? = null
        fun cycle(c: Context) = c.getSharedPreferences("fita", Context.MODE_PRIVATE).getInt("cycle", 0)
        /** Hears every touch over there: the player is awake. */
        var touched: (() -> Unit)? = null
        /** The game whose guide is open: it stays open as its game starts. */
        private var reading: String? = null
        /** While a game is on: whether Cappy is one of the pages, whether she is the one in front, and she herself with the game she came for. */
        private var wanted = false
        private var here = false
        private var company: Pair<String, app.mussi.fita.core.Company>? = null
        /** A game starts, with Cappy beside it or not, or it is over. */
        fun play(with: Boolean) { wanted = with; here = with; company = null; up?.render() }
        /** Opens the guide of the game shown. False with no second screen up. */
        fun note() { up?.guide?.note() }
        /** Something was unlocked: Cappy is as happy about it as the player. */
        fun cheer(new: List<Unlocks.Unlock>) {
            val c = company?.second ?: return
            c.cheer(if (new.size == 1) "You got “${new[0].title}”! +${new[0].coins}" else "${new.size} achievements at once! +${new.sumOf { it.coins }}"); up?.cappy?.getChildAt(0)?.invalidate()
        }
        /** Turns to the game's achievements. False with no second screen up. */
        fun trophies(): Boolean { val v = up ?: return false; v.page = Page.TROPHIES; v.turned = null; here = false; reading = null; v.render(); return true }
        /** Another room or colour. */
        fun look() { up?.let { it.dress(); it.dots.setTextColor(Glass.MINT); it.render() } }
        /** Signed in or out: what was said there is old. */
        fun again() { up?.let { it.trophies.show(null); it.render() } }
        fun guide(): Boolean { up?.open() ?: return false; return true }
        var showing: Showing = Showing.Nothing
            set(value) { field = value; up?.render() }
    }
}
