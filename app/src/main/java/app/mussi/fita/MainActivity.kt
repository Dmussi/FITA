package app.mussi.fita

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.ScreenScraper
import app.mussi.fita.core.Shelf
import app.mussi.fita.core.Systems
import app.mussi.fita.core.Titles
import java.util.concurrent.Executors
import org.json.JSONArray

class MainActivity : Activity() {
    private lateinit var shelf: ShelfView
    private lateinit var systemText: TextView
    private lateinit var countText: TextView
    private lateinit var titleText: TextView
    private lateinit var hints: TextView
    private lateinit var foot: View
    private lateinit var welcome: LinearLayout
    /** Up while folders are read: what is being read, and how far it got. */
    private lateinit var busy: LinearLayout
    private lateinit var busyTitle: TextView
    private lateinit var busyLine: TextView
    private var library: List<Game> = emptyList()
    /** The consoles, and before them the games kept together. */
    private var places: List<Place> = emptyList()
    /** The one in front, in the lobby. */
    private var front = 0
    /** The one whose games are out, or null in the lobby. */
    private var place: Place? = null
    private val collections by lazy { Collections(this) }
    private val plays by lazy { Plays(this) }
    private val marks by lazy { Marks(this, plays) }
    private val saves by lazy { Saves(this) }
    /** Saves have a thread of their own: a long scan must not hold up a game. */
    private val keeper = Executors.newSingleThreadExecutor()
    /** The game whose saves are being looked after before it starts. */
    private var waiting: Game? = null
    @Volatile private var hurry = false
    private val second by lazy { SecondScreen(this) }
    private var games: List<Game> = emptyList()
    private var index = 0
    private var stage = Shelf.Stage.BROWSING
    private var playing = false
    private lateinit var stand: FrameLayout
    /** Behind a game nothing of the shelf is left standing: when an emulator
     *  misses a picture there is nothing of FITA's to see. */
    private fun curtain(down: Boolean) {
        foot.removeCallbacks(lower)
        val to = if (down) View.INVISIBLE else View.VISIBLE
        if (stand.visibility != to) { stand.visibility = to; shelf.visibility = to }
    }
    private val lower = Runnable { curtain(true) }
    private val done = Runnable { Record.end() }
    private var played: Game? = null
    private lateinit var pages: LinearLayout
    private lateinit var sign: ImageView
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("fita", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Look.start(this)
        val dp = { v: Int -> Glass.dp(this, v) }
        shelf = ShelfView(this)
        systemText = Glass.text(this, 15f, bold = true)
        countText = Glass.text(this, 13f, Glass.MUTED).apply { setPadding(dp(10), 0, 0, 0) }
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Glass.panel(context, 18)
            setPadding(dp(12), dp(6), dp(16), dp(6))
            addView(ImageView(context).apply { setImageResource(R.drawable.capy_happy) }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(9) })
            addView(systemText); addView(countText)
        }
        titleText = Glass.text(this, 21f, bold = true).apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(dp(6).toFloat(), 0f, dp(1).toFloat(), 0xB0000000.toInt())
        }
        hints = Glass.text(this, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(dp(14), dp(6), dp(14), dp(6)); setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xB0000000.toInt()) }
        foot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), dp(4)); addView(titleText); addView(hints, LinearLayout.LayoutParams(-2, -2)) }
        welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = Glass.panel(context)
            setPadding(dp(36), dp(28), dp(36), dp(28))
            visibility = View.GONE
        }
        val root = FrameLayout(this).also { stand = it }
        root.addView(shelf, FrameLayout.LayoutParams(-1, -1))
        root.addView(head, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(18), dp(16), 0, 0) })
        root.addView(foot, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        // Cappy with her sign, while a new FITA waits.
        sign = ImageView(this).apply { setImageResource(R.drawable.capy_update); contentDescription = "A new FITA is here. Get it."; adjustViewBounds = true; isFocusable = false; visibility = View.GONE; setOnClickListener { Sounds.play(Sounds.Of.TICK); renew() } }
        root.addView(sign, FrameLayout.LayoutParams(-2, (resources.displayMetrics.heightPixels * .3f).toInt().coerceIn(dp(96), dp(190)), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(14), dp(62)) })
        // The home screen's pages. Where there's no room beside FITA's name they stand under it.
        pages = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = Glass.panel(context, 18); setPadding(dp(4), dp(4), dp(4), dp(4)); visibility = View.GONE
            for (t in listOf(null) + ProfileWindow.Tab.entries) addView(ProfileWindow.pill(this@MainActivity, t, t == null) { if (t != null) profile(t) })
        }
        val tight = resources.displayMetrics.widthPixels < dp(660)
        root.addView(pages, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or if (tight) Gravity.START else Gravity.END).apply { if (tight) setMargins(dp(18), dp(64), 0, 0) else setMargins(0, dp(16), dp(18), 0) })
        root.addView(welcome, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setContentView(root)
        // Start works from any touch screen too.
        head.setOnClickListener { menu() }
        head.isFocusable = false
        head.defaultFocusHighlightEnabled = false
        busy = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Glass.panel(context)
            setPadding(dp(26), dp(20), dp(30), dp(20))
            isClickable = true; isFocusable = false
            addView(CapyRun(context), LinearLayout.LayoutParams(dp(84), dp(84)).apply { rightMargin = dp(16) })
            busyTitle = Glass.text(context, 19f, bold = true)
            busyLine = Glass.text(context, 14f, Glass.MUTED).apply { setPadding(0, dp(6), 0, 0) }
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; minimumWidth = dp(230); addView(busyTitle); addView(busyLine) })
            visibility = View.GONE
        }
        root.addView(busy, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        shelf.onChange = { i, s -> if (place != null) { sound(i, s); index = i.coerceAtLeast(0); stage = s; label(); if (unseen) foot.post { settle() } } }
        shelf.onSystem = { i -> if (place == null && i >= 0) { if (i != front) Sounds.play(Sounds.Of.TICK); front = i; label() } }
        shelf.onEnter = { press() }
        shelf.onPlay = ::play
        shelf.onBarred = { i -> barred(games.getOrNull(i)) }
        shelf.onCappy = ::cappy
        shelf.capy(prefs.getBoolean("capy", true))
        RommHome.arrived = ::arrived
        // Android closed FITA behind a game: its time still counts.
        plays.finish()
        show(Library.kept(this))
        // Once: a library from before sizes were kept doesn't tell a Switch game from its updates.
        val unsized = library.any { it.system.id == "switch" && it.size < 0 } && !prefs.getBoolean("sized", false)
        if ((library.isEmpty() || unsized) && roms() != null) scan()
        prefs.edit().putBoolean("sized", true).apply()
        worker.execute { runCatching { bars.renew() } }
        // The first time, or a setup Android closed halfway.
        val at = prefs.getInt("setup", if (roms() == null) 0 else -1)
        if (at >= 0) foot.post { if (!isDestroyed) setUp(at) }
    }

    /** Opens one of FITA's own screens by name: tools/device looks at each of them this way. */
    override fun onNewIntent(to: Intent) {
        super.onNewIntent(to)
        if (busy.visibility == View.VISIBLE || waiting != null || playing) return
        val name = to.getStringExtra("show") ?: return
        // "in:nes": that console's games.
        if (name.startsWith("in:")) { if (place == null) places.firstOrNull { it.system?.id == name.drop(3) }?.let(::enter); return }
        when (name) {
            "menu" -> menu(); "settings" -> settings(); "looks" -> looks(); "apps" -> AppsWindow(this).show(); "quick" -> QuickPanel(this, second).show()
            "search" -> search(); "time" -> profile(); "club" -> profile(ProfileWindow.Tab.COMMUNITY); "cappy" -> cappy(); "setup" -> if (setup == null) setUp(0)
            "poster" -> poster(); "flag" -> flag(); "art" -> artHome(); "bars" -> bars(); "covers" -> covers(); "sides" -> covers(sides = true)
            "mine" -> profile(ProfileWindow.Tab.APPS); "saver" -> saver(); "board" -> board()
            "romm" -> if (RommHome.on(this)) rommGames()
            "sync" -> syncRoom.open()
            "pair" -> pairRoom.open()
        }
    }

    private var setup: SetupWindow? = null
    private fun setUp(at: Int) {
        setup = SetupWindow(this, object : SetupWindow.Host {
            override val library get() = this@MainActivity.library
            override val roms get() = this@MainActivity.roms()?.let { romsSay() }
            override val art get() = media()?.let(::name)
            override fun games() = pick(ROMS)
            override fun artwork() = pick(MEDIA)
            override fun covers() { if (busy.visibility != View.VISIBLE) this@MainActivity.covers() }
            override fun emulator(s: GameSystem) = this@MainActivity.emulator(s)
            override fun trophies() = account()
            override fun romm() = this@MainActivity.romm()
            override fun saves() = saveSettings()
            override fun savesSay() = saved()
            override fun looked() { shelf.look(); SecondView.look() }
            override fun step(at: Int) { prefs.edit().putInt("setup", at).apply() }
        }, at) { setup = null; label() }.apply { show() }
    }

    /** The shelf is heard: a box passes, opens, shuts, and a game goes in. */
    private fun sound(i: Int, s: Shelf.Stage) {
        if (s == stage) { if (i != index && i >= 0) Sounds.play(Sounds.Of.TICK) }
        else when (s) { Shelf.Stage.OPENING -> Sounds.play(Sounds.Of.OPEN, 180); Shelf.Stage.CLOSING -> Sounds.play(Sounds.Of.SHUT, 250); else -> {} }
    }

    /** The first ROM folder: games that are downloaded go there. */
    private fun roms(): Uri? = prefs.getString("roms", null)?.let(Uri::parse)
    /** All of them. The first keeps the name it had when there was only one. */
    private fun romFolders(): List<Uri> = listOfNotNull(roms()) + runCatching { JSONArray(prefs.getString("roms_more", "[]")).let { a -> List(a.length()) { Uri.parse(a.getString(it)) } } }.getOrDefault(emptyList())
    private fun romFolders(all: List<Uri>) = all.distinct().let { l ->
        prefs.edit().putString("roms", l.firstOrNull()?.toString()).putString("roms_more", JSONArray(l.drop(1).map { it.toString() }).toString()).apply()
    }
    private fun romsSay() = romFolders().let { if (it.size > 1) "${it.size} folders" else name(it.firstOrNull()) }
    private fun media(): Uri? = prefs.getString("media", null)?.let(Uri::parse)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** The whole library is new: back to the consoles, or stay in this one. */
    private fun show(list: List<Game>) {
        library = list
        val out = place != null
        arrange(place?.id ?: prefs.getString("system", null))
        if (out && place != null) enter(place!!) else lobby()
        reach()
        welcome(if (list.isNotEmpty()) null else if (roms() == null) "Welcome to FITA" to "Press A to choose your ROMs folder."
            else "No games found" to "Press A to choose another folder. FITA looks for system folders inside it, like gba, snes and psx.")
        label()
    }

    // ---- Games whose card is out ----------------------------------------

    /** The games in folders that can't be reached now, by [Game.id]. */
    private var away: Set<String> = emptySet()
    private var reaches = 0

    /** Looks which ROM folders are there. Not on [worker]: a scan can keep that one busy for long. */
    private fun reach() {
        val mine = ++reaches; val folders = romFolders(); val all = library
        kotlin.concurrent.thread(isDaemon = true, name = "fita-reach") {
            val now = Library.away(this, folders, all)
            runOnUiThread { if (!isDestroyed && mine == reaches && now != away) { away = now; shelf.away(now); label() } }
        }
    }

    /** A card came or went. Its folders can take a moment to follow. */
    private val cards = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) { reach(); foot.removeCallbacks(again); foot.postDelayed(again, 2000) }
    }
    private val again = Runnable { reach() }

    override fun onStart() {
        super.onStart()
        Record.note("Android shows FITA")
        // An emulator whose window Android makes anew leaves FITA to be seen for a blink. The shelf waits for the player.
        if (!playing) curtain(false)
        SyncEngine.asked = { s -> if (!isDestroyed) toast("$s. Look in Menu > Sync Saves > ${if (SyncEngine.simple(this)) "Device to Device" else "Syncthing"}.") }
        SyncEngine.wake(this)
        val news = android.content.IntentFilter().apply {
            for (a in listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL)) addAction(a)
            addDataScheme("file")
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(cards, news, RECEIVER_NOT_EXPORTED) else registerReceiver(cards, news)
    }

    /** True when [game] can't be played now. The player hears why. */
    private fun barred(game: Game?): Boolean {
        if (game == null || game.id !in away) return false
        toast("This game's card or folder isn't available right now, so it can't be played.")
        reach()
        return true
    }

    /** The first shelf, made anew: what was played or kept has changed. [at] stays in front. */
    private fun arrange(at: String?) {
        places = collections.places(library, plays)
        front = places.indexOfFirst { it.id == at }.let { if (it >= 0) it else places.indexOfFirst { p -> p.system != null }.coerceAtLeast(0) }
        place = place?.let { p -> places.firstOrNull { it.id == p.id } }
        shelf.systems(places, front)
    }

    /** Its games slide in, at [game] or the one looked at last. */
    private fun enter(to: Place, game: Game? = null) {
        place = to
        games = to.games
        index = (if (game != null) games.indexOfFirst { it.key == game.key } else games.indexOfFirst { it.id == prefs.getString("last:${to.id}", null) }).coerceAtLeast(0)
        stage = Shelf.Stage.BROWSING
        front = places.indexOf(to).coerceAtLeast(0)
        prefs.edit().putString("system", to.id).apply()
        shelf.show(games, index)
        label()
    }

    private fun lobby() {
        remember()
        val from = place?.id ?: places.getOrNull(front)?.id
        place = null; games = emptyList(); index = 0; stage = Shelf.Stage.BROWSING
        arrange(from)
        shelf.lobby()
        label()
    }

    private fun remember() { val at = place ?: return; games.getOrNull(index)?.let { prefs.edit().putString("last:${at.id}", it.id).apply() } }

    /** The system of what is in front: the game's own, in a collection. */
    private fun system(): GameSystem? = games.getOrNull(index)?.system ?: places.getOrNull(front)?.system

    private fun welcome(says: Pair<String, String>?) {
        welcome.removeAllViews()
        welcome.visibility = if (says == null) View.GONE else View.VISIBLE
        val (title, body) = says ?: return
        welcome.addView(ImageView(this).apply { setImageResource(if (roms() == null) R.drawable.capybara else R.drawable.capy_thinking) },
            LinearLayout.LayoutParams(Glass.dp(this, 132), Glass.dp(this, 120)).apply { bottomMargin = Glass.dp(this@MainActivity, 12) })
        // As wide as their words: left alone they are as wide as the picture.
        val words = { LinearLayout.LayoutParams(-2, -2) }
        welcome.addView(Glass.text(this, 24f, bold = true).apply { text = title; gravity = Gravity.CENTER }, words())
        welcome.addView(Glass.text(this, 15f, Glass.MUTED).apply { text = body; gravity = Gravity.CENTER; maxWidth = Glass.dp(context, 380); setPadding(0, Glass.dp(context, 10), 0, 0); setLineSpacing(0f, 1.2f) }, words())
        welcome.setOnClickListener { pick(ROMS) }
    }

    private fun label() {
        val g = games.getOrNull(index)
        val here = places.getOrNull(front)
        val gone = g != null && g.id in away
        pages.visibility = if (place == null && library.isNotEmpty()) View.VISIBLE else View.GONE
        val news = place == null && Updater.waiting(this) != null
        if (news != (sign.visibility == View.VISIBLE)) {
            sign.visibility = if (news) View.VISIBLE else View.GONE
            if (news) { sign.scaleX = .4f; sign.scaleY = .4f; sign.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(2f)).start() }
        }
        if (place == null) {
            systemText.text = "FITA"
            countText.text = if (library.isEmpty()) "" else "${library.size} games"
            titleText.text = here?.name.orEmpty()
            hints.text = if (here == null) "START  Menu" else "${here.count}     A  Open${if (extra == Extra.NONE) "" else "     X  ${extra.label}"}     Y  Search     L1 R1  Pages     START  Menu"
        } else {
            systemText.text = place!!.name
            countText.text = "${index + 1} of ${games.size}"
            titleText.text = g?.let { (if (collections.has(Collections.FAVORITES, it)) "♥  " else "") + it.title }.orEmpty()
            hints.text = if (stage == Shelf.Stage.BROWSING || stage == Shelf.Stage.CLOSING) (if (gone) "Card or folder not available" else "A  Open") + "     B  Back     X  Favorite     Y  Search     L1 R1  System     L2 R2  Letter"
                else (if (gone) "Card or folder not available" else "A  Play") + "     B  Put back     R1  Turn Round" + if (g != null && manualHere(g)) "     Y  Manual" else ""
        }
        // With a box open its cover says the title, and words over it don't read.
        val open = place != null && stage != Shelf.Stage.BROWSING
        shelf.open = open && (stage == Shelf.Stage.OPEN || stage == Shelf.Stage.OPENING)
        titleText.visibility = if (open) View.GONE else View.VISIBLE
        hints.background = if (open) Glass.panel(this, 16) else null
        hints.setTextColor(if (open) Glass.INK else Glass.MUTED)
        SecondView.showing = if (g != null) Showing.OneGame(g, if (gone) "Card or folder not available" else plays.words(g)) else here?.let { Showing.Console(it) } ?: Showing.Nothing
        val away = stage == Shelf.Stage.INSERTING || stage == Shelf.Stage.INSIDE
        foot.animate().alpha(if (away) 0f else 1f).setDuration(180).start()
    }

    // ---- Playing --------------------------------------------------------

    private fun play(i: Int) {
        val game = games.getOrNull(i) ?: return shelf.returned()
        if (barred(game)) return shelf.returned()
        remember()
        val drive = DriveSync.on(this)
        if (!saves.active && !drive && !saves.linked) return start(game)
        waiting = game; hurry = false
        // Mostly over before anyone could read it.
        foot.postDelayed({ if (waiting === game) { busyTitle.text = "Looking after your save…"; if (busyLine.text.isEmpty()) busyLine.text = "A  Play now     B  Go back"; busy.visibility = View.VISIBLE } }, 700)
        busyLine.text = ""
        keeper.execute {
            fun tell(s: String) = runOnUiThread { if (waiting === game) busyLine.text = "$s     A  Play now" }
            // First the folders, then this game's own save. A slow line doesn't keep anyone from playing.
            val end = System.currentTimeMillis() + 25_000
            val note = if (!drive) null else { tell("Asking Google Drive…"); runCatching { DriveSync.sync(this, receive = true, tell = ::tell) { hurry || waiting !== game || System.currentTimeMillis() > end } }.getOrElse { it.message } }
            val r = saves.before(game, ::tell) { hurry }.let { Saves.Ready(it.clashes, it.note ?: note) }
            runOnUiThread {
                if (waiting !== game || isDestroyed) return@runOnUiThread
                waiting = null; busy.visibility = View.GONE
                r.note?.let(::toast)
                if (r.clashes.isEmpty()) start(game) else choose(game, r.clashes)
            }
        }
    }

    /** Two devices played on from the same save. The player knows which one matters. */
    private fun choose(game: Game, left: List<Saves.Clash>) {
        val c = left.firstOrNull() ?: return start(game)
        var chosen = false
        val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        fun about(at: Long, size: Long) = "${time.format(java.util.Date(at))}  ·  ${app.mussi.fita.core.SaveNames.size(size)}"
        fun keep(other: Boolean) {
            chosen = true; busyTitle.text = "Keeping that one…"; busyLine.text = ""; busy.visibility = View.VISIBLE
            keeper.execute {
                val r = runCatching { c.keep(other) }
                runOnUiThread { busy.visibility = View.GONE; r.onFailure { toast(it.message ?: "It didn't work. Nothing was changed.") }; choose(game, left.drop(1)) }
            }
        }
        val menu = GlassMenu(this, "Which save?", "Two devices changed ${c.name}. Choose the one to play. FITA keeps a copy of the other.", R.drawable.capy_thinking)
            .row("The one in use here", about(c.ourTime, c.ourSize)) { keep(false) }
            .row(c.where, about(c.time, c.size)) { keep(true) }
            .row("Decide Later", "Play the one in use") { chosen = true; choose(game, left.drop(1)) }
        menu.setOnDismissListener { foot.post { if (!chosen) shelf.returned() } }
        menu.open()
    }

    private fun start(game: Game) {
        val mine = Emulators.chosen(this, game.system.id)?.takeIf { it.player && !app.mussi.fita.core.SwitchFiles.native(game.file) } ?: return dress(game)
        if (!SyncEngine.allowed(this)) {
            var left = false
            GlassMenu(this, "Let FITA play it", "To play games itself, FITA needs Android's leave to read your games and write their saves. Turn it on, come back and start the game again.", R.drawable.capy_thinking)
                .row("Open Android's Settings") { left = true; SyncEngine.allow(this) }.row("Not Now") {}
                .also { m -> m.setOnDismissListener { shelf.returned() } }.open()
            return
        }
        val new = !Player.has(this, mine.core!!); val get = new || !Player.unpacked(this)
        if (get) { busyTitle.text = if (new) "Getting ${mine.name.substringBefore(" (")}…" else "Getting the player ready…"; busyLine.text = "Only this once"; busy.visibility = View.VISIBLE }
        kotlin.concurrent.thread(isDaemon = true, name = "fita-player") {
            val r = runCatching { Player.unpack(this); Player.fetch(this, mine.core) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (get) busy.visibility = View.GONE
                r.onSuccess { dress(game) }.onFailure { Record.note("The player isn't ready: ${it.message}"); toast(if (it is java.io.IOException) "FITA needs the internet to get this emulator, only the first time." else it.message ?: "It didn't work."); shelf.returned() }
            }
        }
    }
    private fun dress(game: Game) {
        val core = if (bars.on) Emulators.chosen(this, game.system.id)?.core else null
        if (core == null || bars.worn(core, game.system.id)) return go(game)
        kotlin.concurrent.thread(isDaemon = true) { runCatching { bars.dress(core, game.system.id) }.onFailure { android.util.Log.w("FITA", "The game keeps the look it had", it) }; runOnUiThread { if (!isDestroyed) go(game) } }
    }
    private fun go(game: Game) {
        // These emulators draw on both screens.
        val both = game.system.id in setOf("nds", "3ds")
        Record.start(this, "${game.system.name} with ${Emulators.chosen(this, game.system.id)?.name}, on Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}")
        // Nano's own emulators take both screens, and nothing of Android's is seen over them.
        val outside = Emulators.chosen(this, game.system.id)?.outside == true
        Emulators.chosen(this, game.system.id).let { ControlsView.wanted = it?.core != null; Commands.target = if (it?.player == true) Player.PORT else 55355 }
        if (both || outside) second.aside() else second.beside()
        plays.start(game)
        // Without a second screen its page lies over the game.
        val alone = both || outside || !second.on || second.other() == null
        Player.panel = alone && PanelActivity.wanted(this); PanelActivity.about(this, game)
        DriveSync.halt = true
        val problem = Emulators.play(this, game)
        if (problem != null) DriveSync.halt = false
        if (problem == null) {
            playing = true; played = game
            if (Commands.target == Player.PORT) GamePage.dress(this, game.system.id)
            // And the guide for other emulators.
            if (alone && !outside) GuideButton.show(this, game)
            Unlocks.start(this, game, if (alone) null else SecondView::cheer)
        } else {
            plays.forget(); second.back(); second.alone(); second.start(); shelf.returned()
            if (Emulators.choices(this, game.system.id).isEmpty()) missing(game.system.name) else toast(problem)
        }
    }

    override fun onResume() {
        super.onResume(); Bars.measure(this)
        Record.note("FITA came to the front")
        foot.removeCallbacks(done); foot.postDelayed(done, 8000)
        curtain(false)
        shelf.onResume()
        GuideButton.hide()
        if (playing) { playing = false; shelf.returned(); if (Nano.here && !NanoActivity.ended) Nano.hush() }
        if (plays.finish()) label()
        fromNano()
        Unlocks.finish(this) { n, coins -> if (!isDestroyed) toast("$n new ${if (n == 1) "achievement" else "achievements"}! $coins ${if (coins == 1) "coin waits" else "coins wait"} for Cappy") }
        settle()
        reach()
        shelf.look()
        syncRoom.returned()
        driveRoom.returned(); pairRoom.returned()
        homeWas?.let { was -> homeWas = null; val now = DeviceApps.home(this); if (now != was) toast(if (now) "FITA is your home screen now." else "FITA isn't your home screen any more.") }
        DriveSync.halt = false
        fun say(s: String?) { if (s != null) runOnUiThread { if (!isDestroyed) toast(s) } }
        // The emulator may still be putting its last bytes down.
        if (DriveSync.on(this) && (played != null || DriveSync.stale(this))) { val wait = played != null; kotlin.concurrent.thread(isDaemon = true, name = "fita-drive") { if (wait) Thread.sleep(2000); say(runCatching { DriveSync.sync(applicationContext) }.getOrElse { it.message }) } }
        if (played != null && !saves.active && saves.linked) kotlin.concurrent.thread(isDaemon = true, name = "fita-send") { Thread.sleep(1500); say(saves.send(quiet = true)) }
        played?.let { g -> played = null; if (saves.active) keeper.execute {
            runCatching { saves.after(g) }.onSuccess { changed -> kotlin.concurrent.thread(isDaemon = true, name = "fita-send") { say(saves.push(g)); if (changed) say(saves.send()) } }.onFailure { say("Saves not copied: ${it.message}") }
        } }
        second.start()
        SecondView.touched = ::awake; awake()
        Store.front = this
        // Each time FITA starts, and once a day for who never closes it. Without internet nothing is said.
        val fresh = !asksNew; asksNew = true
        Updater.look(this, fresh) { if (!isDestroyed) label() }
        label()
    }

    /** After a game in one of Nano's own emulators. The first time FITA makes sure that it can be seen. */
    private fun fromNano() {
        NanoActivity.toldTo?.let { NanoActivity.toldTo = null; NanoActivity.ended = false; toast(it); return }
        val start = Nano.started(this); val end = NanoActivity.ended; NanoActivity.ended = false
        if (start && !Nano.startSeen(this)) unsure("FITA is your home now", "every time the device starts") { Nano.startSeen(this, it) }
        else if (end && Nano.comesBack(this) && !Nano.seen(this)) unsure("Back in FITA", "after games") { Nano.seen(this, it) }
    }
    /** FITA took the screen from Nano's home. Someone has to say that it can be seen, or Nano's home has it again. */
    private fun unsure(title: String, whenever: String, tell: (Boolean) -> Unit) {
        val menu = GlassMenu(this, title, "Can you see this? If nothing is pressed for 20 seconds, Nano's home comes back and FITA won't take its place $whenever.", R.drawable.capy_thinking)
        var answered = false
        val giveUp = Runnable { if (!answered) { answered = true; Record.note("Nobody saw FITA"); tell(false); if (!isDestroyed) menu.dismiss(); Nano.home(this) } }
        menu.row("Yes, I See It") { if (!answered) { answered = true; tell(true) } }
        menu.setOnDismissListener { if (!answered) { answered = true; tell(true) }; foot.removeCallbacks(giveUp) }
        menu.open(); foot.postDelayed(giveUp, 20_000)
    }

    override fun onPause() {
        remember()
        Record.note("FITA left the front")
        foot.removeCallbacks(done)
        // Some emulators let Android think the shelf can still be seen. It goes once the game has had time to come up.
        if (playing) { foot.removeCallbacks(lower); foot.postDelayed(lower, 3000) }
        Store.front = null
        foot.removeCallbacks(idle)
        shelf.onPause()
        super.onPause()
    }

    override fun onStop() {
        Record.note("FITA is out of sight")
        curtain(true)
        unregisterReceiver(cards); foot.removeCallbacks(again)
        saver?.dismiss()
        second.stop()
        // Home was pressed: the second screen goes too. In a game it stays.
        if (!playing) second.close()
        SyncEngine.asked = null; SyncEngine.rest(this, playing)
        super.onStop()
    }

    override fun onDestroy() { RommHome.arrived = null; second.stop(); second.close(); worker.shutdownNow(); keeper.shutdown(); super.onDestroy() }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) return
        awake()
        Glass.bare(window)
    }

    // ---- Buttons --------------------------------------------------------

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val first = e.repeatCount == 0
        if (waiting != null) {
            if (first && (code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER)) hurry = true
            if (first && (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK)) { hurry = true; waiting = null; busy.visibility = View.GONE; shelf.returned() }
            return true
        }
        // Folders or covers being read: nothing else but to stop the covers.
        if (busy.visibility == View.VISIBLE) { if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_BACK) stopped = true; return code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN }
        // The emulator never came up: any button takes the shelf back.
        if (stage == Shelf.Stage.INSIDE) { if (first) { playing = false; second.back(); second.start(); shelf.returned() }; return true }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> shelf.move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> shelf.move(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (first) press()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first && place != null) {
                if (stage == Shelf.Stage.BROWSING) { Sounds.play(Sounds.Of.LEAVE); lobby() } else shelf.back()
            }
            KeyEvent.KEYCODE_BUTTON_L1 -> if (shelf.open) { if (first) turn() } else if (place == null) { if (first) profile(ProfileWindow.Tab.entries.last()) } else system(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (shelf.open) { if (first) turn() } else if (place == null) { if (first) profile(ProfileWindow.Tab.entries.first()) } else system(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> letter(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> letter(1)
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> if (first) menu()
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (first) QuickPanel(this, second).show()
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if (first) cappy()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) system()?.let(::emulator)
            KeyEvent.KEYCODE_BUTTON_X -> if (place == null) { if (first) extra() } else if (first && stage == Shelf.Stage.BROWSING) games.getOrNull(index)?.let(::favorite)
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) { if (stage == Shelf.Stage.BROWSING) search() else if (shelf.open) games.getOrNull(index)?.let(::manual) }
            else -> return super.onKeyDown(code, e)
        }
        return true
    }

    private fun press() {
        if (busy.visibility == View.VISIBLE) return
        if (library.isEmpty()) pick(ROMS)
        else if (place == null) places.getOrNull(front)?.let { Sounds.play(Sounds.Of.ENTER); enter(it) }
        else shelf.press()
    }

    /** L1 and R1 in a console's games: the next one's. */
    private fun system(by: Int) {
        if (places.isEmpty()) return
        if (stage != Shelf.Stage.BROWSING || places.size < 2) return
        remember()
        val at = place!!.id
        arrange(at)
        enter(places[Math.floorMod(places.indexOfFirst { it.id == at } + by, places.size)])
    }

    private fun letter(by: Int) {
        val now = games.getOrNull(index) ?: return
        fun of(i: Int) = Titles.letter(games[i].title)
        val starts = games.indices.filter { it == 0 || of(it) != of(it - 1) }
        val at = starts.indexOfLast { it <= games.indexOf(now) }
        shelf.go(starts[(at + by).coerceIn(starts.indices)])
    }

    // ---- Menus ----------------------------------------------------------

    private fun name(uri: Uri?) = uri?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringAfter(':') }.getOrNull() } ?: "Not set"

    private fun menu() {
        if (busy.visibility == View.VISIBLE) return
        val game = games.getOrNull(index); val at = system()
        val menu = GlassMenu(this, "FITA")
        if (place == null) Updater.waiting(this)?.let { v -> menu.row("Get the New FITA", v.substringAfter("-")) { renew() } }
        if (game != null) menu.row("Guide", if (GuideShelf(this, game).any()) "Kept" else "Find One") {
            if (!second.on || second.other() == null || !SecondView.guide()) GuideDialog(this, game) { offer() }.show()
        }
        if (game != null && Trophies.has(game)) menu.row("Achievements", if (Trophies.player(this) == null) "Sign In" else null) {
            if (Trophies.player(this) == null) account() else if (!second.on || second.other() == null || !SecondView.trophies()) TrophyWindow(this, game).show()
        }
        // Copies from when FITA made them for everyone can still be put back.
        if (game != null && (saves.active || saves.copies(game).isNotEmpty())) menu.row("Older Saves") { copies(game) }
        if (game != null && Scraper.ready(this) && Scraper.player(this) != null) menu.row("Get Artwork") { artwork(game) }
        if (game != null && manualHere(game)) menu.row("Manual", if (game.art["manuals"] != null) "Kept" else null) { manual(game) }
        // FITA's own player has all of them in, and remembers the last.
        if (game != null && game.discs.size > 1 && !game.file.endsWith(".m3u", true) && Emulators.chosen(this, game.system.id)?.player != true) menu.row("Start With Another Disc", "${game.discs.size} discs") {
            val which = GlassMenu(this, game.title, "Usually it starts with disc 1. With a built-in emulator you change discs while you play, on the Game controls page.")
            for ((n, d) in game.discs.withIndex()) which.row("Disc ${app.mussi.fita.core.Discs.number(d.file) ?: (n + 1)}") { game.first = n; toast("Disc ${app.mussi.fita.core.Discs.number(d.file) ?: (n + 1)} is next. Press A to play.") }
            which.open()
        }
        if (game != null) menu.row("Status", marks.of(game)?.label ?: "None") { ProfileWindow.pick(this, marks, game) { toast("${game.title}: ${marks.of(game)?.label ?: "No status"}") } }.row("Collections") { collections() }
        if (Emulators.retroArch(this) != null || Player.here(this)) menu.row("Fill the Black Bars", if (bars.on) "On" else "Off") { bars() }
        if (library.isNotEmpty()) menu.row("Search", "Y") { search() }.row("Profile") { profile() }.row("Community", "Games of the Month") { profile(ProfileWindow.Tab.COMMUNITY) }
        menu.row("Visit Cappy", "R3") { cappy() }
        menu.row(if (NameBoard.up) "Put Cappy's Board Away" else "Stamp Cappy's Board", NameBoard.name(this)) { board() }
        if (RommHome.on(this)) menu.row("RomM Games", RommHome.busy.let { if (it == 0) null else "$it on the way" }) { rommGames() }
        menu.row("Apps", "On This Device") { profile(ProfileWindow.Tab.APPS) }
        menu.row("Get Apps") { AppsWindow(this).show() }
        if (Saver.any(library)) menu.row("Screen Saver", if (place == null && extra == Extra.SAVER) "X" else null) { saver() }
        menu.row("Quick Settings", "L3") { QuickPanel(this, second).show() }
        if (at != null) menu.row("Emulator for ${at.name}", Emulators.chosen(this, at.id)?.name ?: "None") { emulator(at) }
        if (game == null && collections.names.isNotEmpty()) menu.row("Collections") { collections() }
        menu.row("Sync Saves", saved()) { saveSettings() }
        menu.row("Settings") { settings() }
        menu.open()
    }

    private fun settings(at: Int = 0) {
        val menu = GlassMenu(this, "Settings")
        menu.row("Games and Artwork") { files() }
        menu.row("Accounts") { accounts() }
        menu.row("Look and Sound", Look.themeName(this)) { looks() }
        menu.row("Guide Button in Games", if (!GuideButton.wanted(this)) "Off" else if (GuideButton.allowed(this)) "On" else "Not Allowed Yet") { if (GuideButton.wanted(this) && GuideButton.allowed(this)) { GuideButton.want(this, false); settings() } else guideButton() }
        if (Player.here(this) && (second.other() == null || !second.on)) menu.row("Start + Select in Games", if (PanelActivity.wanted(this)) "FITA's Controls" else "Emulator's Menu") { PanelActivity.want(this, !PanelActivity.wanted(this)); settings(menu.at) }
        if (second.other() != null) menu.row("Second Screen", if (second.on) "On" else "Off") { second.on = !second.on; settings() }
        if (second.other() != null && second.on) menu.row("Cappy While You Play", if (second.cappy) "On" else "Off") { second.cappy = !second.cappy; settings() }
        if (second.other() != null && second.on) menu.row("Change the Artwork There", second.cycle.let { if (it == 0) "Off" else "Every $it Seconds" }) { second.cycle = CYCLES[(CYCLES.indexOf(second.cycle) + 1) % CYCLES.size]; settings(menu.at) }
        menu.row("Screen Saver", Saver.say(Saver.after(this))) { Saver.after(this, Saver.TIMES[(Saver.TIMES.indexOf(Saver.after(this)) + 1) % Saver.TIMES.size]); awake(); settings(menu.at) }
        menu.row("X on the Consoles", extra.label) { extra = Extra.entries[(extra.ordinal + 1) % Extra.entries.size]; label(); settings(menu.at) }
        menu.row("Name on Cappy's Board", NameBoard.name(this) ?: "None") { boardName() }
        menu.row("FITA as Home Screen", if (DeviceApps.home(this)) "On" else "Off") { homeScreen() }
        menu.row("Check for a New FITA", packageManager.getPackageInfo(packageName, 0).versionName?.substringAfter("-")) {
            toast("Looking…")
            Updater.look(this, true, { why -> toast("FITA couldn't look for a new version. $why") }) { v -> label(); if (v != null) update(v) else toast("You have the newest FITA.") }
        }
        menu.row("Set Up FITA Again") { setUp(0) }
        if (Nano.here) menu.row("Start the Device in FITA", if (!Nano.starts(this)) "Off" else if (Nano.able(this)) "On" else "Needs Permission") {
            // While something is missing, this asks for it and doesn't turn it off.
            val on = !Nano.starts(this) || !Nano.able(this); Nano.starts(this, on)
            if (on && !Nano.able(this)) {
                val ask = GlassMenu(this, "Start the Device in FITA", "FITA needs two permissions to come up by itself: to see notifications, which is how Nano wakes it, and to display over other apps, so that it may open without a touch.", R.drawable.capy_thinking)
                if (!Nano.wakes(this)) ask.row("Allow Notifications") { runCatching { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }.onFailure { toast("This device has no page for that.") } }
                if (!android.provider.Settings.canDrawOverlays(this)) ask.row("Allow Display over Other Apps") { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.onFailure { toast("This device has no page for that.") } }
                ask.row("Not Now") { settings(menu.at) }.open()
            }
            else { if (on) toast("The next time the device starts, Nano's home shows first and FITA follows."); settings(menu.at) }
        }
        if (Nano.here) menu.row("Go to Nano's Home") { Nano.home(this) }
        if (Nano.here) menu.row("After a Nano Game", if (Nano.comesBack(this)) "Back to FITA" else "Nano's Home") { Nano.comesBack(this, !Nano.comesBack(this)); settings() }
        Record.read(this)?.let { all -> menu.row("What FITA Did in the Last Game") { record(all) } }
        menu.row("Credits") { credits() }
        menu.open(at)
    }

    private fun romSettings() {
        val all = romFolders()
        val menu = GlassMenu(this, "ROM Folders", "The games in all of them stand on one shelf." + if (all.size > 1 && RommHome.on(this)) " Downloaded games go into the first." else "")
        for (tree in all) menu.row(name(tree), storage(tree)) { romFolder(tree) }
        menu.row("Add Another Folder") { pick(MORE) }
        menu.row("Back") { files() }
        menu.open()
    }

    private fun romFolder(tree: Uri) {
        val all = romFolders()
        val menu = GlassMenu(this, name(tree), if (all.size > 1) "Removing it takes its games off the shelf. The files stay where they are." else null)
        if (tree == all.first()) menu.row("Choose a Different Folder") { pick(ROMS) }
        if (all.size > 1) menu.row("Remove") { dropRoms(tree) }
        menu.row("Back") { romSettings() }
        menu.open()
    }

    private fun dropRoms(tree: Uri) {
        romFolders(romFolders() - tree)
        // Android's leave is one for the whole app: another use of the folder still needs it.
        if (tree != media() && tree !in saves.folders && !bars.uses(tree)) for (right in listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION, Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
            runCatching { contentResolver.releasePersistableUriPermission(tree, right) }
        // Off the shelf even when the folders that are left can't be read now.
        val left = library.filter { !Library.lies(it, tree) }
        worker.execute { Library.keep(this, left) }
        show(left); scan()
    }

    /** Two folders can have one name, on the device and on its card. */
    private fun storage(tree: Uri) = runCatching { DocumentsContract.getTreeDocumentId(tree).substringBefore(':', "") }.getOrDefault("").let {
        if (tree.authority != "com.android.externalstorage.documents" || it.isEmpty()) null else if (it == "primary" || it == "home") "This device" else "Card $it"
    }

    private fun files() {
        val menu = GlassMenu(this, "Games and Artwork")
        menu.row("Scan for Games") { if (roms() == null) pick(ROMS) else scan() }
        if (roms() == null) menu.row("ROM Folder", name(null)) { pick(ROMS) } else menu.row("ROM Folders", romsSay()) { romSettings() }
        menu.row("Artwork Folder", name(media())) { pick(MEDIA) }
        if (Scraper.ready(this)) menu.row("ScreenScraper", Scraper.player(this) ?: "Sign In") { scraper() }
        val bare = Covers.missing(library).size
        menu.row("Get Missing Covers", if (bare == 0) "None missing" else "$bare games") { if (bare > 0) covers() else toast("Every game has its cover.") }
        val half = Covers.half(library).size
        if (half > 0) menu.row("Get Backs and Spines", "$half games") { covers(sides = true) }
        menu.row("Where FITA Keeps Artwork", Covers.home(this)?.let { h -> Covers.places(this).firstOrNull { it.second == h }?.first ?: "Not here now" } ?: "In the app") { artHome() }
        menu.row("Back") { settings() }
        menu.open()
    }
    /** The pictures FITA fetched, in a folder that can go to another device. */
    private fun artHome() {
        val now = Covers.home(this)
        val menu = GlassMenu(this, "Where FITA Keeps Artwork", "In a folder of its own, your artwork stays when FITA is deleted, and you can copy or sync it to another device. Choose the same place there, and FITA uses what it finds. On a memory card it simply moves with the card. Your ES-DE artwork only comes along when you copy it in.")
        val esde = media()
        fun to(place: java.io.File?, all: Boolean) {
            if (place == now) return files()
            if (!SyncEngine.allowed(this)) { GlassMenu(this, "Let FITA reach the folder", "Android has to allow FITA to reach your files. Turn it on, come back and choose again.", R.drawable.capy_thinking).row("Open Android's Settings") { SyncEngine.allow(this) }.row("Not Now") { files() }.open(); return }
            busyTitle.text = "Moving your artwork…"; busyLine.text = ""; busy.visibility = View.VISIBLE
            worker.execute {
                val r = runCatching { Covers.move(this, place) { n, all -> runOnUiThread { busyLine.text = "$n of $all" } }; Covers.count(place ?: java.io.File(filesDir, "art")) }
                runOnUiThread {
                    busy.visibility = View.GONE; if (isDestroyed) return@runOnUiThread
                    r.onFailure { toast(it.message ?: "It didn't work. Nothing was changed.") }.onSuccess { if (all && esde != null) bring(esde) else { toast(if (place == null) "$it pictures are in the app." else "$it pictures are in FITA/artwork."); scan() } }
                }
            }
        }
        menu.row((if (now == null) "✓  " else "") + "In the App", "Goes with the app") { to(null, false) }
        for ((name, folder) in Covers.places(this)) menu.row((if (now == folder) "✓  " else "") + name, "FITA/artwork") {
            if (esde == null || folder == now) to(folder, false)
            else GlassMenu(this, "Your ES-DE artwork too?", "FITA can copy it into its folder, so that one folder has everything for another device. The ES-DE folder stays as it is, so the copy takes extra room.")
                .row("Everything") { to(folder, true) }.row("Only What FITA Fetched") { to(folder, false) }.row("Back") { artHome() }.open()
        }
        if (now != null && esde != null) menu.row("Copy ES-DE Artwork Here", name(esde)) { bring(esde) }
        menu.row("Back") { files() }
        menu.open()
    }
    /** Copies the player's ES-DE artwork beside FITA's own. */
    private fun bring(esde: Uri) {
        if (!SyncEngine.allowed(this)) { toast("Android doesn't let FITA reach its folder now."); return }
        val mine = ++scans; stopped = false; val games = library
        busyTitle.text = "Copying your ES-DE artwork…"; busyLine.text = "Looking what there is     B  Stop"; busy.visibility = View.VISIBLE
        worker.execute {
            val r = runCatching { Covers.bring(this, esde, games, { n, all -> runOnUiThread { if (mine == scans) busyLine.text = "$n of $all     B  Stop" } }) { stopped || isDestroyed } }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE
                r.onFailure { toast(it.message ?: "Your ES-DE artwork couldn't be copied.") }
                    .onSuccess { (n, lost) -> toast((if (stopped) "Stopped. " else "") + "$n files from ES-DE are in FITA/artwork." + if (lost > 0) " $lost couldn't be copied: choose it again to try them once more." else "") }
                scan()
            }
        }
    }

    private fun saved() = listOfNotNull(if (DriveSync.on(this)) "Google Drive" else null, if (SyncEngine.on(this) && SyncEngine.simple(this)) "Device to Device" else if (saves.linked) "Syncthing" else null, if (RommHome.savesOn(this)) "RomM" else null).joinToString(", ").ifEmpty { "Off" }
    /** What it was before Android's page was opened for it. */
    private var homeWas: Boolean? = null
    private fun homeScreen() {
        val on = DeviceApps.home(this)
        GlassMenu(this, "FITA as Home Screen", if (on) "The Home button brings you to FITA. Choose another home app in Android's settings to change it back." else "Then the Home button brings you to FITA, and so does turning the device on. Your other apps are on the Apps page: L1 on the shelf. You can change it back at any time.", if (on) R.drawable.capy_happy else R.drawable.capy_excited)
            .row(if (on) "Change It" else "Choose FITA in Android's Settings") { homeWas = on; if (!DeviceApps.chooseHome(this)) { homeWas = null; toast("This device has no page for it.") } }.row(if (on) "Keep It" else "Not Now") { settings() }.open()
    }

    // ---- The screen saver ------------------------------------------------------

    private var saver: Saver? = null
    /** What X does on the consoles. */
    private enum class Extra(val label: String) { SAVER("Screen Saver"), APPS("Apps"), CAPPY("Visit Cappy"), NONE("Nothing") }
    private var extra: Extra
        get() = Extra.entries.firstOrNull { it.name == prefs.getString("x", null) } ?: Extra.SAVER
        set(e) = prefs.edit().putString("x", e.name).apply()
    private fun extra() = when (extra) { Extra.SAVER -> saver(); Extra.APPS -> profile(ProfileWindow.Tab.APPS); Extra.CAPPY -> cappy(); Extra.NONE -> {} }
    /** Cappy with the player's name and the date, over this and whatever comes next on the screen. */
    private fun board() {
        if (busy.visibility == View.VISIBLE || playing || waiting != null) return
        val name = NameBoard.name(this) ?: return boardName()
        if (!NameBoard.ready(this)) { GlassMenu(this, "Cappy's Name Board", "To show her over your games and apps, Android asks you to allow FITA to display over other apps.", R.drawable.capy_happy)
            .row("Open Android's Settings") { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.onFailure { toast("This device has no page for that.") } }
            .row("Not Now") {}.open(); return }
        if (NameBoard.up) return NameBoard.hide()
        if (!NameBoard.stamp(this)) toast("Android didn't let her on the screen.")
        // Once: how to handle her.
        else if (!prefs.getBoolean("board told", false)) { prefs.edit().putBoolean("board told", true).apply(); toast("Drag her with a finger, resize her with two, drop her on the ✕ when you're done.") }
    }
    private fun boardName() = GlassAsk(this, "What should Cappy write?", "Your name goes on her board, with today's date.", "Your name", start = NameBoard.name(this).orEmpty()) { n ->
        NameBoard.name(this, n); NameBoard.hide(); board()
    }.show()

    private fun saver() {
        if (saver != null || busy.visibility == View.VISIBLE || playing || waiting != null || setup != null) return
        val all = library.filter { it.id !in away }
        if (!Saver.any(all)) return toast("The screen saver shows your games' artwork. Get some first, under Settings > Games and Artwork.")
        val s = Saver(this, all, { g -> SecondView.showing = Showing.OneGame(g, plays.words(g)) }, ::show)
        saver = s
        s.closed = { saver = null; if (!isDestroyed) { label(); awake() } }
        s.show()
    }
    private val idle = Runnable { if (Saver.after(this) > 0 && Saver.any(library) && stage == Shelf.Stage.BROWSING && (hasWindowFocus() || SecondActivity.up != null)) saver() }
    /** Something was pressed, or a window was closed: the wait begins again. */
    private fun awake() { foot.removeCallbacks(idle); val m = Saver.after(this); if (m > 0 && !playing) foot.postDelayed(idle, m * 60_000L) }
    override fun onUserInteraction() { super.onUserInteraction(); awake() }

    private fun accounts() {
        GlassMenu(this, "Accounts")
            .row("RetroAchievements", Trophies.player(this) ?: "Sign In") { account() }
            .row("RomM", if (RommHome.on(this)) RommHome.host(this) else "Sign In") { romm() }
            .row("Back") { settings() }.open()
    }

    private fun looked() { shelf.effort(); shelf.look(); SecondView.look() }
    private fun looks() {
        LookPanel(this, ::looked, Pair({ prefs.getBoolean("capy", true) }, { on: Boolean -> prefs.edit().putBoolean("capy", on).apply(); shelf.capy(on) }), ::poster, ::flag) { image(PICTURE) }.show()
    }
    private fun image(what: Int) { runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), what) }.onFailure { toast("This device has no picture picker.") } }

    /** What hangs by the window. */
    private fun poster() {
        val menu = GlassMenu(this, "Poster", if (Look.isOwn(this)) "It hangs in FITA's own rooms, not in your picture." else "It hangs by the window, in the light of the room. Each theme keeps its own.")
        if (library.isNotEmpty()) menu.row("A Game's Box", "Choose") { SearchWindow(this, library) { g -> hang(g.title) { Art.load(this, g.art["covers"], 1200) ?: error("${g.title} has no box art.") } }.show() }
        menu.row("My Own Picture", "Choose") { image(POSTER) }
        for (p in Decor.posters) menu.row(p.name, if (Decor.ours(this)?.id == p.id) "✓" else null, thumb = Decor.picture(this, p, true)) { Decor.hang(this, p); looked(); looks() }
        if (!Look.theme(this).blank) menu.row("Space", if (Decor.poster(this) == null) "✓" else null) { Decor.noPoster(this); looked(); looks() }
        menu.row("Back") { looks() }.open()
    }
    private fun hang(name: String, picture: () -> android.graphics.Bitmap) {
        worker.execute { val r = runCatching { Decor.hang(this, picture(), name) }; runOnUiThread { if (!isDestroyed) { r.onSuccess { looked() }.onFailure { toast(it.message ?: "That picture can't be read. Try another one.") }; looks() } } }
    }
    private fun flag() {
        kotlin.concurrent.thread(isDaemon = true) {
            val all = Decor.flags(this); val now = Decor.flag(this)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val menu = GlassMenu(this, "Flag", "It hangs on the board, above the lamp. L1 and R1 go faster.")
                for (f in all) menu.row(f.name, if (f.code == now) "✓" else null, thumb = f.picture) { Decor.flag(this, f.code); if (NameBoard.up) NameBoard.stamp(this); looked(); looks() }
                menu.open(all.indexOfFirst { it.code == now })
            }
        }
    }

    // ---- The black bars ----------------------------------------------------

    private val bars by lazy { Bars(this) }
    /** A game's own edges, mirrored where the screen would be black. RetroArch draws it. */
    private fun bars(at: Int = 0) {
        if (bars.blind() && !Player.here(this)) {
            GlassMenu(this, "Fill the Black Bars", "The RetroArch from Google Play can't see files FITA makes. The one in Get Apps can. Before you change: removing RetroArch can delete its saves, so copy them first.", R.drawable.capy_thinking)
                .row("Get Apps") { AppsWindow(this, AppsWindow.EMULATORS).show() }.row("Back") { menu() }.open()
            return
        }
        val menu = GlassMenu(this, "Fill the Black Bars", if (!bars.on) "Games that don't fill the screen get their own edges mirrored in the black bars. It works in FITA's built-in emulators and in RetroArch, for handhelds and older consoles. Your settings there are kept and come back when you turn it off."
            else "Changes show the next time you start a game.")
        menu.row("Fill the Black Bars", if (bars.on) "On" else "Off") { if (bars.on) fill(false) else fillBars() }
        if (bars.on) {
            fun <T> next(all: List<T>, now: T) = all[(all.indexOf(now) + 1) % all.size]
            menu.row("Reflection", bars.light.label) { bars.light = next(app.mussi.fita.core.Mirror.Light.entries, bars.light); fill(true, 1) }
            menu.row("Dark Line", bars.line.label) { bars.line = next(app.mussi.fita.core.Mirror.Line.entries, bars.line); fill(true, 2) }
            menu.row("Game Position", bars.place.label) { bars.place = next(app.mussi.fita.core.Mirror.Place.entries, bars.place); fill(true, 3) }
            menu.row("Integer Scale", if (bars.whole) "On" else "Off") { bars.whole = !bars.whole; fill(true, 4) }
            menu.row("Screen Looks", "Dots, LCD, CRT") { screens() }
        }
        menu.row("Back") { menu() }
        menu.open(at)
    }
    /** What each system's games are seen on: a look of FITA's own shader, on the game and not on its reflection. */
    private fun screens(at: Int = 0) {
        val mine = library.map { it.system.id }.toSet().let { ids -> app.mussi.fita.core.Mirror.systems.filter { it.id in ids } }.ifEmpty { app.mussi.fita.core.Mirror.systems }
        val (small, tv) = mine.partition { it.id in app.mussi.fita.core.Mirror.handhelds }
        val menu = GlassMenu(this, "Screen Looks", "Make games look like the screen they were made for. The reflection stays clean. You'll see it the next time you start a game.")
        var n = 0
        fun line(name: String, ids: List<String>) {
            val here = n++; val looks = ids.map(bars::look).distinct()
            menu.row(name, looks.singleOrNull()?.let(bars::label) ?: "Mixed") { look(name, ids, here) }
        }
        if (small.size > 1) line("All Handhelds", small.map { it.id })
        if (tv.size > 1) line("All TV Consoles", tv.map { it.id })
        for (s in small + tv) line(s.name, listOf(s.id))
        val last = n
        menu.row("Strength", bars.strength.label) { val all = app.mussi.fita.core.Mirror.Strength.entries; bars.strength = all[(bars.strength.ordinal + 1) % all.size]; fill(true) { screens(last) } }
        menu.row("Back") { bars(5) }
        menu.open(at)
    }
    private fun look(name: String, ids: List<String>, at: Int) {
        val now = ids.map(bars::look).distinct().singleOrNull(); val all = app.mussi.fita.core.Mirror.Look.entries
        val pictures = intArrayOf(R.drawable.screen_none, R.drawable.screen_grid, R.drawable.screen_dots, R.drawable.screen_lcd, R.drawable.screen_lines, R.drawable.screen_crt)
        val menu = GlassMenu(this, name)
        for (l in all) menu.row(if (l.name == now) "✓  ${l.label}" else l.label, l.about, pictures[l.ordinal]) { bars.look(ids, l.name); fill(true, work = { bars.restyle(ids) }) { screens(at) } }
        val own = now?.takeIf { n -> all.none { it.name == n } }
        menu.row(if (own != null) "✓  RetroArch Shaders" else "RetroArch Shaders", own?.let(bars::label) ?: "All of them, also combined") { stack(name, ids, at) }
        if (ids.size == 1 && now != null) menu.row("Fine-Tune", bars.tuned(ids[0]).size.let { if (it == 0) "As it came" else "$it changed" }) { tune(name, ids, at, now) }
        menu.row("Back") { screens(at) }
        menu.open(all.indexOfFirst { it.name == now }.let { if (it >= 0) it else if (own != null) all.size else 0 })
    }
    /** A look's settings for one system. Beside a game in FITA's own player they can be seen while they move. */
    private fun tune(name: String, ids: List<String>, at: Int, worn: String) {
        var knobs = emptyList<app.mussi.fita.core.Slang.Knob>(); val id = ids[0]
        fill(true, work = { knobs = bars.knobs(worn, true) }, says = "Reading its settings…") {
            if (knobs.isEmpty()) { look(name, ids, at); return@fill }
            val now = LinkedHashMap(bars.tuned(id, worn))
            TuneWindow(this, "$name  ·  ${if (worn == app.mussi.fita.core.Mirror.Look.NONE.name) "Fine-Tune" else bars.label(worn)}", knobs, now.mapNotNull { (k, v) -> v.toFloatOrNull()?.let { k to it } }.toMap(),
                { k, v -> if (v == k.start) now.remove(k.id) else now[k.id] = k.says(v); bars.tune(id, worn, now) }, { now.clear(); bars.tune(id, worn, now) }, { if (!isDestroyed) look(name, ids, at) }).show()
        }
    }
    private fun wear(ids: List<String>, look: String, then: () -> Unit) = fill(true, work = { bars.choose(ids, look) { s -> runOnUiThread { busyLine.text = s } } }, says = "Getting the shader…", then = then)

    /** The shaders on a system's games, one on top of the other. */
    private fun stack(name: String, ids: List<String>, at: Int, lit: Int = 0) {
        val now = ids.map(bars::look).distinct().singleOrNull().orEmpty(); val all = bars.stack(now); val top = bars.top(now)
        if (all.isEmpty()) return kinds(name, ids, at, emptyList(), 0)
        val menu = GlassMenu(this, "Shaders for $name", "The first one is drawn first, and each next one on top of it. Colors go before dots or lines. The reflection stays clean. If a game fills the whole screen, that mix doesn't work: take one out.")
        for ((i, p) in all.withIndex()) menu.row("${i + 1}.  ${bars.label(p)}", app.mussi.fita.core.Slang.kind(p)) {
            fun set(next: List<String>, where: Int) = wear(ids, bars.look(next, top)) { stack(name, ids, at, where) }
            val one = GlassMenu(this, bars.label(p))
            if (i > 0) one.row("Move Up", "Draw it earlier") { set(all.toMutableList().apply { add(i - 1, removeAt(i)) }, i - 1) }
            if (i < all.size - 1) one.row("Move Down", "Draw it later") { set(all.toMutableList().apply { add(i + 1, removeAt(i)) }, i + 1) }
            one.row("Change It") { kinds(name, ids, at, all, i) }
            one.row("Take It Out") { val next = all.toMutableList().apply { removeAt(i) }; if (next.isEmpty()) wear(ids, top.name) { screens(at) } else set(next, 0) }
            one.row("Back") { stack(name, ids, at, i) }
            one.open()
        }
        if (all.size < 6) menu.row("Add a Shader on Top") { kinds(name, ids, at, all, all.size) }
        val looks = app.mussi.fita.core.Mirror.Look.entries; val here = all.size + if (all.size < 6) 1 else 0
        menu.row("FITA's Look on Top", top.label) { wear(ids, bars.look(all, looks[(top.ordinal + 1) % looks.size])) { stack(name, ids, at, here) } }
        menu.row("Video Driver", bars.driver.label) { val d = app.mussi.fita.core.Mirror.Driver.entries; bars.driver = d[(bars.driver.ordinal + 1) % d.size]; wear(ids, now) { stack(name, ids, at, here + 1) } }
        menu.row("Back") { screens(at) }
        menu.open(lit)
    }
    /** Every shader RetroArch has that goes with the reflection. The chosen one becomes number [to] of those that are [there]. */
    private fun kinds(name: String, ids: List<String>, at: Int, there: List<String>, to: Int) {
        val menu = GlassMenu(this, "RetroArch Shaders", "For $name. FITA takes the one you choose from RetroArch and puts it on the game only. One your RetroArch doesn't have is downloaded. Some are heavy: if a game gets slow, choose another. FITA starts these games with the Vulkan driver, and you can change that on the next page.")
        val top = ids.map(bars::look).distinct().singleOrNull()?.takeIf { there.isNotEmpty() }?.let(bars::top) ?: app.mussi.fita.core.Mirror.Look.NONE
        fun choose(path: String) { val next = there.toMutableList(); if (to < next.size) next[to] = path else next.add(path); wear(ids, bars.look(next, top)) { stack(name, ids, at, to) } }
        val now = there.getOrNull(to)
        for (r in bars.recent) menu.row(if (r == now) "✓  ${bars.label(r)}" else bars.label(r), "Recent") { choose(r) }
        val first = listOf("handheld", "crt", "scanlines")
        for ((_, all) in bars.shaders.groupBy { it.substringBefore('/') }.toList().sortedBy { (k, _) -> first.indexOf(k).let { if (it < 0) 9 else it } }) {
            val kind = app.mussi.fita.core.Slang.kind(all.first())
            menu.row(kind, "${all.size}") {
                val list = GlassMenu(this, kind, "L1 and R1 jump through the list.")
                for (p in all) list.row(if (p == now) "✓  ${bars.label(p)}" else bars.label(p)) { choose(p) }
                list.row("Back") { kinds(name, ids, at, there, to) }
                list.open(all.indexOf(now).coerceAtLeast(0))
            }
        }
        menu.row("Back") { if (there.isEmpty()) look(name, ids, at) else stack(name, ids, at) }
        menu.open()
    }
    private fun fillBars() {
        if (bars.ready && (!bars.direct || SyncEngine.allowed(this))) return fill(true)
        // With RetroArch's app its folder is chosen. For FITA's own player alone it's known.
        if (!bars.direct && (!Player.here(this) || Emulators.retroArch(this) != null && !bars.blind())) { retroFolder(); return }
        if (SyncEngine.allowed(this)) { worker.execute { val r = runCatching { bars.own() }; runOnUiThread { if (!isDestroyed) r.onSuccess { fill(true) }.onFailure { toast(it.message ?: "It didn't work.") } } }; return }
        GlassMenu(this, "Let FITA reach the folder", "The built-in emulators keep their settings in the RetroArch folder. Android has to allow FITA to reach your files. Turn it on, come back and try again.", R.drawable.capy_thinking)
            .row("Open Android's Settings") { SyncEngine.allow(this) }.row("Not Now") { bars() }.open()
    }
    private fun retroFolder() = GlassMenu(this, "Choose RetroArch's folder", "It's called RetroArch, in the device's own storage. Open it, then choose Use This Folder. Close RetroArch first.", R.drawable.capy_thinking)
        .row("Choose the Folder") { pick(RETRO) }.row("Not Now") { bars() }.open()

    private fun fill(on: Boolean, at: Int = 0, work: () -> Unit = { if (on) bars.turnOn() else bars.turnOff() }, says: String = if (on) "Setting it up…" else "Putting everything back…", then: () -> Unit = { bars(at) }) {
        if (busy.visibility == View.VISIBLE) return
        busyTitle.text = says; busyLine.text = ""; busy.visibility = View.VISIBLE
        worker.execute {
            val r = runCatching(work)
            runOnUiThread {
                busy.visibility = View.GONE; if (isDestroyed) return@runOnUiThread
                r.onFailure { toast(it.message ?: "It didn't work.") }.onSuccess { if (!on) toast("Everything is as it was.") }
                if (r.isFailure && on && !bars.on && !bars.direct) retroFolder() else then()
            }
        }
    }

    // ---- Saves ----------------------------------------------------------

    private fun saveSettings() {
        val menu = GlassMenu(this, "Sync Saves", "Keep your saves the same on all your devices. One of these is enough.")
        if (DriveSync.ready(this)) menu.row("Google Drive", if (!DriveSync.signed(this)) "Sign In" else DriveSync.folders(this).size.let { if (it == 0) "Add a Folder" else if (it == 1) "1 Folder" else "$it Folders" }) { drive() }
        if (SyncEngine.can(this)) menu.row("Device to Device", if (SyncEngine.on(this)) "On" else "No Account") { pairRoom.open() }
        menu.row("Syncthing", if (SyncEngine.on(this)) "On" else if (saves.app) "Connected" else "Off") { syncRoom.open() }
        if (RommHome.may(this)) menu.row("RomM", if (!RommHome.savesOn(this)) "Off" else if (saves.folders.isEmpty()) "Add a Folder" else "On") { rommSaves() }
        menu.row("Close") {}
        menu.open()
    }

    /** RomM keeps saves by game, so FITA has to know where they lie. */
    private fun rommSaves() {
        val on = RommHome.savesOn(this)
        val menu = GlassMenu(this, "Saves in RomM", if (!on) "FITA gets a game's newest save from your RomM server before you play it, and sends yours there after." else if (saves.folders.isEmpty()) "Now add the folders where your emulators keep their saves, like RetroArch's saves."
            else "FITA looks for each game's save in these folders. Before RomM's replaces one, it's copied: that copy is under Older Saves in the game's menu.")
        if (on) {
            for (t in saves.folders) menu.row(saves.name(t), "Remove") {
                GlassMenu(this, "Stop looking in it?", "${saves.name(t)} stays as it is, and so do the saves in RomM.", R.drawable.capy_thinking).row("Keep It") { rommSaves() }.row("Stop") { saves.drop(t); rommSaves() }.open()
            }
            menu.row("+  Add a Save Folder") { pick(SAVES) }
            menu.row("Turn It Off") { RommHome.saves(this, false); toast("Saves stay on this device. Those in RomM stay there."); saveSettings() }
        } else menu.row("Turn It On") { RommHome.saves(this, true); rommSaves() }
        menu.row("Back") { saveSettings() }.open()
    }

    private fun drive() {
        if (DriveSync.signed(this)) return driveRoom.open()
        busyTitle.text = "Asking Google…"; busyLine.text = ""; busy.visibility = View.VISIBLE
        kotlin.concurrent.thread(isDaemon = true) {
            var window: CodeWindow? = null
            val r = runCatching {
                val d = DriveSync.drive(this); val code = d.begin()
                val shown = java.util.concurrent.CountDownLatch(1)
                runOnUiThread { busy.visibility = View.GONE; if (!isDestroyed) window = CodeWindow(this, code.address, code.code).apply { show() }; shown.countDown() }
                shown.await()
                d.finish(code) { isDestroyed || window?.gone != false }
            }
            runOnUiThread {
                busy.visibility = View.GONE; if (isDestroyed) return@runOnUiThread
                window?.dismiss()
                r.onFailure { toast(it.message ?: "It didn't work.") }
                if (DriveSync.signed(this)) driveRoom.open() else saveSettings()
            }
        }
    }

    // ---- RomM -------------------------------------------------------------

    private fun rommGames() {
        val r = RommHome.romm(this) ?: return romm()
        RommWindow(this, r, { library }, { roms() }, { pick(ROMS) }) { g -> unseen = false; remember(); arrange(g.system.id); places.firstOrNull { it.system === g.system }?.let { enter(it, g) } }.show()
    }

    private fun romm() {
        if (RommHome.on(this)) {
            GlassMenu(this, "RomM", "Signed in at ${RommHome.host(this)}. Downloaded games go into your ROM folder.").row("Look at the Games") { rommGames() }
                .row("Sign Out") { keeper.execute { runCatching { RommHome.leave(this); saves.forget("RomM") }; runOnUiThread { toast("Signed out. Your games and saves stay where they are.") } } }.row("Close") {}.open()
            return
        }
        GlassAsk(this, "Your RomM Server", "Its address, as you type it in your browser. FITA never asks for your password.", "192.168.1.20:8080 or romm.example.com") { typed ->
            busyTitle.text = "Looking for RomM…"; busyLine.text = ""; busy.visibility = View.VISIBLE
            kotlin.concurrent.thread(isDaemon = true) {
                val r = runCatching { val (base, _) = Romm.meet(typed); base to Romm.begin(base, RommHome.device(this), "FITA on ${android.os.Build.MODEL}") }
                runOnUiThread {
                    busy.visibility = View.GONE; if (isDestroyed) return@runOnUiThread
                    r.onSuccess { (base, code) -> if (code != null) approve(base, code) else trade(base) }.onFailure { toast(it.message ?: "It didn't work.") }
                }
            }
        }.show()
    }

    private fun approve(base: String, code: Romm.Code) {
        val window = CodeWindow(this, code.address, code.code, scan = true).apply { show() }
        kotlin.concurrent.thread(isDaemon = true) {
            val r = runCatching { Romm.finish(base, code) { isDestroyed || window.gone } }
            runOnUiThread { if (!isDestroyed) { window.dismiss(); r.onSuccess { if (it != null) signed(base, it) }.onFailure { toast(it.message ?: "It didn't work.") } } }
        }
    }

    /** An older RomM shows the code itself. */
    private fun trade(base: String) = GlassAsk(this, "A Code from RomM", "In RomM's settings open Client API Tokens. Make one that may read ROMs and platforms, and read and write assets for your saves. Pair it, and type its code here within a minute.", "ABCD-2345") { typed ->
        busyTitle.text = "Signing in…"; busyLine.text = ""; busy.visibility = View.VISIBLE
        kotlin.concurrent.thread(isDaemon = true) {
            val r = runCatching { Romm.trade(base, typed) }
            runOnUiThread { busy.visibility = View.GONE; if (!isDestroyed) r.onSuccess { signed(base, it) }.onFailure { toast(it.message ?: "It didn't work.") } }
        }
    }.show()

    private fun signed(base: String, pass: Romm.Pass) { RommHome.enter(this, base, pass); toast("Signed in to RomM"); rommGames() }

    /** Games that came from RomM join the library at once, and the shelf when nothing is moving on it. */
    private var unseen = false
    private fun arrived(new: List<Game>) {
        library = Library.with(library, new); unseen = true
        val all = library; worker.execute { Library.keep(this, all) }
        settle()
    }
    private fun settle() {
        if (!unseen || playing || waiting != null || busy.visibility == View.VISIBLE || place != null && stage != Shelf.Stage.BROWSING) return
        unseen = false; remember()
        if (place == null) places.getOrNull(front)?.let { prefs.edit().putString("system", it.id).apply() }
        show(library)
    }

    private var folderFor: ((String) -> Unit)? = null
    private var folderNone: (() -> Unit)? = null
    private val syncRoom by lazy { SyncRoom(this, saves, rooms) }
    private val driveRoom by lazy { DriveRoom(this, rooms) }
    private val pairRoom by lazy { PairRoom(this, saves, rooms) }
    private val rooms = object : SyncRoom.Host {
        override fun busy(what: String?) { if (what != null) { busyTitle.text = what; busyLine.text = "" }; busy.visibility = if (what != null) View.VISIBLE else View.GONE }
        override fun toast(what: String) = this@MainActivity.toast(what)
        override fun folder(none: () -> Unit, then: (String) -> Unit) { folderFor = then; folderNone = none; pick(SYNC) }
        override fun app() = syncthing()
        override fun back() = saveSettings()
    }
    /** The Syncthing app on this device, for those who have it. */
    private fun syncthing() {
        if (saves.app) {
            GlassMenu(this, "Syncthing", "FITA waits for your newest saves before a game, and sends them on after it.").row("Keep It") { saveSettings() }.row("Disconnect") { saves.unlink(); saveSettings() }.open()
            return
        }
        GlassAsk(this, "Connect Syncthing", "Open Syncthing on this device and copy its API key: in Syncthing-Fork it is under Settings, Syncthing Options. Then hold a finger on the line to paste it.", "API key", secret = true) { key ->
            busyTitle.text = "Looking for Syncthing…"; busyLine.text = ""; busy.visibility = View.VISIBLE
            keeper.execute {
                val r = runCatching { saves.link(key.trim()) }
                runOnUiThread { busy.visibility = View.GONE; toast(r.getOrElse { it.message ?: "It didn't work." }); saveSettings() }
            }
        }.show()
    }

    /** The copies of a game's saves, to go back to one. */
    private fun copies(game: Game) {
        keeper.execute {
            val all = saves.copies(game)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                val menu = GlassMenu(this, "Saves of ${game.title}", if (all.isEmpty()) "No copies yet. FITA makes one when you play it, if its save is in one of the folders you chose for RomM." else "Choose one to go back to it. The saves you have now are copied first.")
                for (c in all) menu.row(time.format(java.util.Date(c.time)), "${c.files.size} ${if (c.files.size == 1) "file" else "files"}, ${app.mussi.fita.core.SaveNames.size(c.size)}") {
                    GlassMenu(this, "Go back to this save?", "${time.format(java.util.Date(c.time))}: ${c.files.joinToString { it.name }}. Close the game in its emulator first, or it may write over it.", R.drawable.capy_thinking)
                        .row("Keep What I Have") {}
                        .row("Go Back to It") {
                            busyTitle.text = "Putting it back…"; busyLine.text = ""; busy.visibility = View.VISIBLE
                            keeper.execute { val r = runCatching { saves.restore(game, c) }; runOnUiThread { busy.visibility = View.GONE; toast(r.fold({ "Done. The save you had is in the list too." }, { it.message ?: "It didn't work." })) } }
                        }.open()
                }
                menu.row("Close") {}
                menu.open()
            }
        }
    }

    /** Signs in to RetroAchievements, or out. */
    private fun account() {
        val who = Trophies.player(this)
        if (who != null) {
            GlassMenu(this, "RetroAchievements", "Signed in as $who. Achievements are earned in your emulator, signed in there too.")
                .row("Keep It") {}.row("Sign Out") { Trophies.leave(this); SecondView.again(); toast("Signed out") }.open()
            return
        }
        GlassMenu(this, "RetroAchievements", "FITA shows your achievements beside your games. It needs your username, and the web API key from the site's settings page. Both stay on this device.", R.drawable.capy_excited)
            .row("Sign In") {
                GlassAsk(this, "RetroAchievements", "Your username on retroachievements.org.", "Username") { user ->
                    GlassAsk(this, "Web API Key", "From the site's settings page, under Keys. Hold a finger on the line to paste it.", "Key", secret = true) { key ->
                        busyTitle.text = "Signing in…"; busyLine.text = ""; busy.visibility = View.VISIBLE
                        worker.execute {
                            val r = runCatching { Trophies.enter(this, user.trim(), key.trim()) }
                            runOnUiThread {
                                busy.visibility = View.GONE; SecondView.again()
                                toast(r.fold({ "Welcome, ${Trophies.player(this)}: $it points" }, { it.message ?: "It didn't work." }))
                            }
                        }
                    }.show()
                }.show()
            }
            .row("Open the Site's Settings Page") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Trophies.KEYS))) } }
            .row("Not Now") {}
            .open()
    }

    @Volatile private var stopped = false
    private fun covers(sides: Boolean = false) {
        val mine = ++scans; stopped = false; val want = if (sides) Covers.half(library) else Covers.missing(library)
        busyTitle.text = if (sides) "Getting backs and spines…" else "Getting covers…"; busyLine.text = "B  Stop"; busy.visibility = View.VISIBLE
        worker.execute {
            val got = runCatching {
                Covers.fetch(this, library, want, { system, done, all, found -> runOnUiThread { if (mine == scans) { busyLine.text = "$system  ·  $done of $all, $found found     B  Stop"; setup?.refresh("$system: $done of $all looked at, $found found") } } }) { stopped || isDestroyed }
            }
            got.onSuccess { if (it.second > 0) Library.keep(this, it.first) }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE
                got.onSuccess { (list, n) -> if (n > 0) show(list); toast(if (sides) (if (n == 0) "Nothing more found for these games." else "$n ${if (n == 1) "game has" else "games have"} more of their boxes now") else if (n == 0) "No covers found for these games." else "$n ${if (n == 1) "game has its cover" else "games have their covers"} now") }
                    .onFailure { toast("Covers can't be reached. Is there internet?") }
                setup?.refresh("")
            }
        }
    }

    /** ScreenScraper: signing in and out, and getting what the games lack. */
    private fun scraper() {
        val who = Scraper.player(this)
        if (who == null) {
            GlassMenu(this, "ScreenScraper", "Covers, real cartridges, spines, screenshots and descriptions, with your own free account from screenscraper.fr. Your password is kept locked on this device and goes to ScreenScraper only.", R.drawable.capy_excited)
                .row("Sign In") {
                    GlassAsk(this, "ScreenScraper", "Your username on screenscraper.fr.", "Username") { user ->
                        GlassAsk(this, "Password", "It goes to ScreenScraper only.", "Password", secret = true) { pass ->
                            busyTitle.text = "Signing in…"; busyLine.text = ""; busy.visibility = View.VISIBLE
                            kotlin.concurrent.thread(isDaemon = true) {
                                val r = runCatching { Scraper.enter(this, user.trim(), pass) }
                                runOnUiThread {
                                    busy.visibility = View.GONE; if (isDestroyed) return@runOnUiThread
                                    r.onSuccess { toast("Welcome, ${user.trim()}!"); scraper() }.onFailure { toast((it as? Scraper.Sorry)?.message ?: "ScreenScraper can't be reached. Is there internet?") }
                                }
                            }
                        }.show()
                    }.show()
                }
                .row("Make an Account") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Scraper.SITE))) } }
                .row("Not Now") {}.open()
            return
        }
        val want = Scraper.missing(library)
        val menu = GlassMenu(this, "ScreenScraper", "Signed in as $who. Your own artwork stays as it is, FITA only adds what is missing. ${Scraper.lines(this).let { if (it == 1) "Your account may ask for one thing at a time" else "Your account may ask for $it things at once" }}, and you can stop at any time. For one game alone, use Get Artwork in its menu.")
        for ((system, games) in want.groupBy { it.system }) menu.row(system.name, "${games.size} to find") { scrape(games) }
        if (want.map { it.system }.distinct().size > 1) menu.row("All Systems", "${want.size} to find") { scrape(want) }
        menu.row("Sign Out") { Scraper.leave(this); toast("Signed out. The artwork stays.") }.row("Close") {}.open()
    }

    private fun scrape(want: List<Game>) {
        if (want.isEmpty() || busy.visibility == View.VISIBLE) return
        val mine = ++scans; stopped = false
        busyTitle.text = "Asking ScreenScraper…"; busyLine.text = "B  Stop"; busy.visibility = View.VISIBLE
        worker.execute {
            val new = ArrayList<Game>()
            val end = runCatching { Scraper.fetch(this, want, { new += it }, { system, done, all, found -> runOnUiThread { if (mine == scans) busyLine.text = "$system  ·  $done of $all, $found found${Scraper.lines(this).let { if (it > 1) "  ·  $it at once" else "" }}     B  Stop" } }) { stopped || isDestroyed } }
                .getOrElse { "Something went wrong. What was found is kept." }
            val list = if (new.isEmpty()) null else Library.with(library, new).also { Library.keep(this, it) }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE; if (list != null) show(list)
                val n = new.size; val got = if (n == 0) "Nothing new was found." else "$n ${if (n == 1) "game has" else "games have"} new artwork."
                if (end != null) GlassMenu(this, "ScreenScraper", "$got\n\n$end").row("OK") {}.open() else toast(got)
            }
        }
    }

    private fun turn() { Sounds.play(Sounds.Of.SHUT); shelf.flip() }

    private fun manualHere(g: Game) = g.art["manuals"] != null || Scraper.ready(this)

    /** The booklet from the box: read at once, or fetched the first time. */
    private fun manual(game: Game, hit: Scraper.Hit? = null) {
        if (hit == null) game.art["manuals"]?.let { ManualWindow(this, game, it).show(); return }
        if (Scraper.player(this) == null) return scraper()
        if (busy.visibility == View.VISIBLE) return
        val mine = ++scans; stopped = false
        busyTitle.text = "Getting the manual…"; busyLine.text = "B  Stop"; busy.visibility = View.VISIBLE
        worker.execute {
            var told = 0L
            val r = runCatching { Scraper.manual(this, game, hit, { n -> if (n - told > 200_000) { told = n; runOnUiThread { if (mine == scans) busyLine.text = "%.1f MB     B  Stop".format(n / 1e6) } } }) { stopped || isDestroyed } }
            val new = r.getOrNull()?.let { game.with(art = game.art + ("manuals" to it)) }
            if (new != null) Library.keep(this, library.map { if (it.id == new.id) new else it })
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE
                r.onFailure { e ->
                    if (e is Scraper.Sorry && !e.end && hit == null) GlassMenu(this, "No Manual Found", "${e.message} It may be there under another name.")
                        .row("Search by Name") { named(game, ScreenScraper.asked(game.title), true) }.row("Close") {}.open()
                    else toast((e as? Scraper.Sorry)?.message ?: "The manual didn't arrive. Is there internet?")
                }
                if (new == null) return@runOnUiThread
                library = library.map { if (it.id == new.id) new else it }; games = games.map { if (it.id == new.id) new else it }
                games.indexOfFirst { it.id == new.id }.let { if (it >= 0) shelf.again(it, new) }
                label(); ManualWindow(this, new, new.art.getValue("manuals")).show()
            }
        }
    }

    /** One game's artwork: by its file, or by a name the player gives. */
    private fun artwork(game: Game) {
        val menu = GlassMenu(this, "Artwork", "For ${game.title}. A hack or a translation is often not known by its file: search for its name, or for the game it was made from.")
            .row("Find by Its File") { scrape(game) { Scraper.one(this, game) } }
            .row("Search by Name") { named(game, ScreenScraper.asked(game.title), false) }
        if (Covers.isPicked(this, game)) menu.row("Undo My Pick") { Covers.unpickAll(this, game); scan() }
        menu.row("Back") { this@MainActivity.menu() }.open()
    }

    /** Finds a game by its name, for its artwork or only for its [manual]. */
    private fun named(game: Game, start: String, manual: Boolean) {
        val what = if (manual) "manual" else "artwork"
        GlassAsk(this, if (manual) "Search Manuals" else "Search Artwork", "The name of the game whose $what ${game.title} should have.", "Name", start = start) { name ->
            if (busy.visibility == View.VISIBLE) return@GlassAsk
            val mine = ++scans; stopped = false
            busyTitle.text = "Asking ScreenScraper…"; busyLine.text = name.trim(); busy.visibility = View.VISIBLE
            worker.execute {
                val r = runCatching { Scraper.search(this, game, name) }
                runOnUiThread {
                    if (isDestroyed || mine != scans) return@runOnUiThread
                    busy.visibility = View.GONE
                    val all = r.getOrElse { toast((it as? Scraper.Sorry)?.message ?: "ScreenScraper can't be reached. Is there internet?"); return@runOnUiThread }
                    val hits = if (manual) all.filter { it.manual } else all
                    val menu = GlassMenu(this, if (hits.isEmpty()) "Nothing Found" else if (manual) "Whose Manual?" else "Whose Artwork?", if (hits.isEmpty()) "ScreenScraper has no ${if (manual) "manual for" else "game called"} “${name.trim()}”. Try fewer words, or the game a hack was made from." else if (manual) "For ${game.title}. These have one." else "For ${game.title}. It takes the place of the artwork there now. You can undo it.")
                    for (h in hits) menu.row(h.name, listOf(h.system, h.year).filter { it.isNotEmpty() }.joinToString("  ·  ")) { if (manual) manual(game, h) else scrape(game) { Scraper.pick(this, game, h) } }
                    menu.row("Search Again") { named(game, name.trim(), manual) }.row("Close") {}.open()
                }
            }
        }.show()
    }

    /** Gets one game's artwork, FITA's own anew: for a wrong or an ugly one. */
    private fun scrape(game: Game, how: () -> Game) {
        if (busy.visibility == View.VISIBLE) return
        val mine = ++scans; stopped = false
        busyTitle.text = "Asking ScreenScraper…"; busyLine.text = game.title; busy.visibility = View.VISIBLE
        worker.execute {
            val r = runCatching(how)
            val list = r.getOrNull()?.let { new -> Library.with(library, listOf(new)).also { Library.keep(this, it) } }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE; if (list != null) show(list)
                toast(r.fold({ "${game.title} has its artwork now." }, { (it as? Scraper.Sorry)?.message ?: "ScreenScraper can't be reached. Is there internet?" }))
            }
        }
    }

    /** Her own room. Not while a game is on its way in. */
    private fun cappy() {
        if (busy.visibility == View.VISIBLE || waiting != null || playing) return
        PetWindow(this, plays.total()).show()
    }

    /** Once, after the first guide that was read here. */
    private fun offer() {
        val g = games.getOrNull(index)
        if (GuideButton.wanted(this) || prefs.getBoolean("guide offered", false) || g == null || !GuideShelf(this, g).any() || isFinishing) return
        prefs.edit().putBoolean("guide offered", true).apply(); guideButton()
    }
    private fun guideButton() {
        GlassMenu(this, "Read it while you play?", "A small Cappy waits at the edge of your game. Tap her for the guide, and close it to play on. Android asks you to let FITA show over other apps. You can change this in Settings.", R.drawable.capy_thinking)
            .row("Turn It On") {
                GuideButton.want(this, true)
                if (GuideButton.allowed(this)) toast("She'll be there in your next game.")
                else runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
                    .onFailure { toast("Allow it in Android's settings: Apps > FITA > Display over other apps.") }
            }.row("Not Now") {}.open()
    }

    private fun search() {
        if (library.isEmpty() || busy.visibility == View.VISIBLE) return
        SearchWindow(this, library, ::show).show()
    }
    /** That game, in front on its own shelf. */
    private fun show(game: Game) { remember(); places.firstOrNull { it.system === game.system }?.let { enter(it, game) } }
    private fun profile(tab: ProfileWindow.Tab = ProfileWindow.Tab.YOU) { if ((library.isNotEmpty() || tab == ProfileWindow.Tab.APPS) && busy.visibility != View.VISIBLE) ProfileWindow(this, library, plays, marks, tab, ::show).show() }

    private fun favorite(game: Game) { if (collections.flip(Collections.FAVORITES, game)) { shelf.love(); Sounds.play(Sounds.Of.LOVE) }; label() }

    /** Which collections the game in front is in. In the lobby: which there are. */
    private fun collections(at: Int = 0) {
        val game = games.getOrNull(index)
        val menu = GlassMenu(this, "Collections", if (game != null) "Choose where ${game.title} belongs. Each collection stands on the first shelf." else "To put a game in one, open the menu on that game.")
        if (game != null) {
            for ((i, n) in (listOf(Collections.FAVORITES) + collections.names).withIndex())
                menu.row(n, if (collections.has(n, game)) "✓" else null) { collections.flip(n, game); label(); collections(i) }
            menu.row("New Collection…") {
                GlassAsk(this, "New Collection", "${game.title} goes in it.", "Its name") { typed ->
                    val n = typed.trim().take(40)
                    collections.make(n); if (!collections.has(n, game)) collections.flip(n, game)
                    label(); toast("$n is on the first shelf")
                }.show()
            }
        } else for (n in collections.names) menu.row("Delete $n…") {
            GlassMenu(this, "Delete $n?", "Only the collection goes. Its games stay.", R.drawable.capy_thinking).row("Keep It") {}.row("Delete It") { collections.drop(n); lobby() }.open()
        }
        menu.row("Close") {}
        menu.open(at)
    }

    private fun update(version: String) {
        GlassMenu(this, "A new FITA is here", "Version $version. Your games, folders and guides stay as they are.", R.drawable.capy_excited)
            .row("Get It") { renew() }
            .row("Not Now") {}
            .open()
    }

    /** Gets the new FITA. Android still asks before it goes in. */
    private fun renew() {
        if (busy.visibility == View.VISIBLE) return
        val self = Updater.self(this)
        busyTitle.text = "Getting the new FITA…"; busyLine.text = ""; busy.visibility = View.VISIBLE
        Store.onChange = { Store.state(self)?.let { s -> busyLine.text = s.says; if (!s.busy) { busy.visibility = View.GONE; Store.onChange = null; toast(s.says) } } }
        Store.get(this, self)
    }

    /** For when FITA is seen over a game: what to send its maker. */
    private fun record(all: String) {
        val lines = all.lines()
        GlassMenu(this, "The last game", (if (lines.size > 12) "…\n" else "") + lines.takeLast(12).joinToString("\n"), R.drawable.capy_thinking)
            .row("Copy All of It") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("FITA", all)); toast("Copied.") }
            .row("Close") {}
            .open()
    }

    private fun credits() {
        GlassMenu(this, "Credits", "FITA and Cappy the capybara are made by Diego Mussi, with ChatGPT and Claude. FITA is free software under the GNU GPL, version 3.\n\n" +
            "Cartridge art for Game Boy, Game Boy Color, Game Boy Advance, NES, Super Nintendo, Mega Drive, Master System, Game Gear, Lynx, " +
            "Neo Geo Pocket and WonderSwan: slot. for Android by Baggio94, a port of slot. by Brandon Kowalski, with artwork by Markus. GPL-3.0.\n\n" +
            "Games marked Built In are played by RetroArch, by the libretro team, GPL-3.0, built with small changes, and each core is by its own makers under its own licence.\n\nSyncing is done by Syncthing, by the Syncthing Authors, MPL-2.0.\n\nCovers, game details and RetroArch's shaders come from libretro, and game details from ScreenScraper too. More covers, backs and spines come from the LaunchBox Games Database.\n\nThe flags are from flag-icons by Panayiotis Lipiridis, MIT.\n\nConsole and game names, designs and covers belong to their makers. FITA isn't connected with them.", R.drawable.capy_wink)
            .row("FITA on GitHub", "Source and licences") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Dmussi/FITA"))) } }
            .row("Close") {}
            .open(1)
    }

    private fun emulator(system: GameSystem) {
        val all = Emulators.choices(this, system.id)
        if (all.isEmpty()) return missing(system.name)
        val now = Emulators.chosen(this, system.id)?.id
        val menu = GlassMenu(this, system.name, "What plays every ${system.name} game.", R.drawable.capy_thinking)
        for (c in all) menu.row(c.name, if (c.id == now) "Current" else null) {
            Emulators.choose(this, system.id, c.id)
        }
        menu.row("Get More", "Opens Get Apps") { AppsWindow(this, AppsWindow.EMULATORS).show() }
        menu.open(all.indexOfFirst { it.id == now })
    }

    private fun missing(name: String) {
        GlassMenu(this, "No emulator for $name", "Get one here, then try again.", R.drawable.capy_thinking)
            .row("Get Apps") { AppsWindow(this, AppsWindow.EMULATORS).show() }
            .row("Not Now") {}
            .open()
    }

    private fun pick(what: Int) {
        runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or if (what != MEDIA) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0).apply {
            if (what == RETRO) putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:RetroArch"))
        }, what) }
            .onFailure { toast("This device has no folder picker.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(what: Int, result: Int, data: Intent?) {
        val tree = data?.data
        if (what == SYNC) {
            val then = folderFor; val none = folderNone; folderFor = null; folderNone = null
            if (result != RESULT_OK || tree == null) { none?.invoke(); return }
            val path = runCatching { Library.pathOf(tree, DocumentsContract.getTreeDocumentId(tree)) }.getOrNull()
            if (path == null) { toast("FITA can't reach that folder. Choose one on the device or its card."); none?.invoke() } else then?.invoke(path)
            return
        }
        if (result != RESULT_OK || tree == null) return
        if (what == POSTER) return hang("My Picture") { Art.load(this, tree, 1600) ?: error("That picture can't be read. Try another one.") }
        if (what == PICTURE) {
            worker.execute {
                val r = runCatching { Look.take(this, tree) }
                runOnUiThread { if (!isDestroyed) r.onSuccess { Look.theme(this, null); looked(); looks() }.onFailure { toast("That picture can't be read. Try another one.") } }
            }
            return
        }
        if (what == RETRO) {
            if (runCatching { contentResolver.takePersistableUriPermission(tree, Saves.RIGHTS) }.isFailure) return toast("Android didn't let FITA have that folder.")
            worker.execute { val why = bars.choose(tree); runOnUiThread { if (!isDestroyed) { if (why != null) { toast(why); bars() } else fill(true) } } }
            return
        }
        if (what == SAVES) {
            runCatching { contentResolver.takePersistableUriPermission(tree, Saves.RIGHTS) }.onSuccess { saves.add(tree) }.onFailure { toast("Android didn't let FITA have that folder.") }
            rommSaves(); return
        }
        // Writing is only for games the player downloads. A folder that can't be written still plays.
        if (what == MEDIA || runCatching { contentResolver.takePersistableUriPermission(tree, Saves.RIGHTS) }.isFailure)
            runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        when (what) {
            ROMS -> romFolders(listOf(tree) + romFolders().drop(1))
            MORE -> romFolders(romFolders() + tree)
            else -> prefs.edit().putString("media", tree.toString()).apply()
        }
        if (what == MEDIA) asked = true
        if (roms() != null) scan()
    }

    private var asked = false
    /** Games but no artwork folder yet: asked once, right after the first scan. */
    private fun artwork() {
        if (asked || setup != null) return
        asked = true
        GlassMenu(this, "Add your artwork?", "Choose your ES-DE folder, or the downloaded_media folder inside it. Covers, screenshots and descriptions go on the boxes and the second screen.", R.drawable.capy_excited)
            .row("Choose the Folder") { pick(MEDIA) }
            .row("Not Now") {}
            .open()
    }

    private var scans = 0
    private fun scan() {
        val from = romFolders().ifEmpty { return }
        val before = library
        val art = media()
        val mine = ++scans
        welcome.visibility = View.GONE
        busyTitle.text = if (library.isEmpty()) "Looking for games…" else "Reading your folders…"
        busyLine.text = "This can take a minute on a big card."
        busy.visibility = View.VISIBLE
        worker.execute {
            val found = runCatching {
                Library.scan(this, from, art, before) { system, games ->
                    runOnUiThread { if (mine == scans) { busyLine.text = if (games == 0) system else "$system  ·  $games ${if (games == 1) "game" else "games"} so far"; setup?.refresh("${busyLine.text}…") } }
                }
            }
            found.onSuccess { Library.keep(this, it.games) }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE
                found.onSuccess { it.games.let { all -> show(all); if (all.isNotEmpty() && media() == null) artwork()
                    toast("${all.size} ${if (all.size == 1) "game" else "games"}" + if (it.lost.isEmpty()) "" else ". Can't read ${it.lost.joinToString(", ", transform = ::name)} now, so its games stay as they were.") } }
                    .onFailure { show(library); toast("The ROM folder can't be read. Choose it again.") }
                setup?.refresh("")
            }
        }
    }

    private companion object { const val ROMS = 1; const val MEDIA = 2; const val SAVES = 3; const val PICTURE = 4; const val RETRO = 5; const val MORE = 6; const val SYNC = 7; var asksNew = false; const val POSTER = 8; val CYCLES = listOf(0, 5, 10, 20, 30) }
}
