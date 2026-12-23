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
import app.mussi.fita.core.Shelf
import app.mussi.fita.core.Systems
import app.mussi.fita.core.Titles
import java.util.concurrent.Executors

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
    private var systems: List<GameSystem> = emptyList()
    /** The console in front, in the lobby. */
    private var front = 0
    /** The console whose games are out, or null in the lobby. */
    private var system: GameSystem? = null
    private val second by lazy { SecondScreen(this) }
    private var games: List<Game> = emptyList()
    private var index = 0
    private var stage = Shelf.Stage.BROWSING
    private var playing = false
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("fita", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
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
        val root = FrameLayout(this)
        root.addView(shelf, FrameLayout.LayoutParams(-1, -1))
        root.addView(head, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(18), dp(16), 0, 0) })
        root.addView(foot, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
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

        shelf.onChange = { i, s -> if (system != null) { index = i.coerceAtLeast(0); stage = s; label() } }
        shelf.onSystem = { i -> if (system == null && i >= 0) { front = i; label() } }
        shelf.onEnter = { press() }
        shelf.onPlay = ::play
        shelf.capy(prefs.getBoolean("capy", true))
        show(Library.kept(this))
        if (library.isEmpty() && roms() != null) scan()
    }

    private fun roms(): Uri? = prefs.getString("roms", null)?.let(Uri::parse)
    private fun media(): Uri? = prefs.getString("media", null)?.let(Uri::parse)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** The whole library is new: back to the consoles, or stay in this one. */
    private fun show(list: List<Game>) {
        library = list
        systems = list.map { it.system }.distinct()
        val was = system ?: Systems[prefs.getString("system", null) ?: ""]
        front = systems.indexOf(was).coerceAtLeast(0)
        shelf.systems(systems, front)
        if (system != null && system in systems) enter(system!!) else lobby()
        welcome(if (list.isNotEmpty()) null else if (roms() == null) "Welcome to FITA" to "Press A to choose your ROMs folder."
            else "No games found" to "Press A to choose another folder. FITA looks for system folders inside it, like gba, snes and psx.")
        label()
    }

    /** A console's games slide in, at the one looked at last. */
    private fun enter(to: GameSystem) {
        system = to
        games = library.filter { it.system === to }
        index = games.indexOfFirst { it.id == prefs.getString("last:${to.id}", null) }.coerceAtLeast(0)
        stage = Shelf.Stage.BROWSING
        front = systems.indexOf(to).coerceAtLeast(0)
        prefs.edit().putString("system", to.id).apply()
        shelf.show(games, index)
        label()
    }

    private fun lobby() {
        remember()
        system = null; games = emptyList(); index = 0; stage = Shelf.Stage.BROWSING
        shelf.lobby(); shelf.go(front)
        label()
    }

    private fun remember() { games.getOrNull(index)?.let { prefs.edit().putString("last:${it.system.id}", it.id).apply() } }

    private fun welcome(says: Pair<String, String>?) {
        welcome.removeAllViews()
        welcome.visibility = if (says == null) View.GONE else View.VISIBLE
        val (title, body) = says ?: return
        welcome.addView(ImageView(this).apply { setImageResource(if (roms() == null) R.drawable.capybara else R.drawable.capy_thinking) },
            LinearLayout.LayoutParams(Glass.dp(this, 132), Glass.dp(this, 120)).apply { bottomMargin = Glass.dp(this@MainActivity, 12) })
        welcome.addView(Glass.text(this, 24f, bold = true).apply { text = title; gravity = Gravity.CENTER })
        welcome.addView(Glass.text(this, 15f, Glass.MUTED).apply { text = body; gravity = Gravity.CENTER; maxWidth = Glass.dp(context, 380); setPadding(0, Glass.dp(context, 10), 0, 0); setLineSpacing(0f, 1.2f) })
        welcome.setOnClickListener { pick(ROMS) }
    }

    private fun label() {
        val g = games.getOrNull(index)
        val console = systems.getOrNull(front)
        if (system == null) {
            systemText.text = "FITA"
            countText.text = if (library.isEmpty()) "" else "${library.size} games"
            titleText.text = console?.name.orEmpty()
            val n = library.count { it.system === console }
            hints.text = if (console == null) "START  Menu" else "$n ${if (n == 1) "game" else "games"}     A  Open     START  Menu"
        } else {
            systemText.text = system!!.name
            countText.text = "${index + 1} of ${games.size}"
            titleText.text = g?.title.orEmpty()
            hints.text = if (stage == Shelf.Stage.BROWSING || stage == Shelf.Stage.CLOSING) "A  Open     B  Consoles     L1 R1  System     L2 R2  Letter"
                else "A  Play     B  Put back"
        }
        // With a box open its cover says the title, and words over it don't read.
        val open = system != null && stage != Shelf.Stage.BROWSING
        titleText.visibility = if (open) View.GONE else View.VISIBLE
        hints.background = if (open) Glass.panel(this, 16) else null
        hints.setTextColor(if (open) Glass.INK else Glass.MUTED)
        SecondView.showing = if (g != null) Showing.OneGame(g)
            else console?.let { c -> Showing.Console(c, library.count { it.system === c }) } ?: Showing.Nothing
        val away = stage == Shelf.Stage.INSERTING || stage == Shelf.Stage.INSIDE
        foot.animate().alpha(if (away) 0f else 1f).setDuration(180).start()
    }

    // ---- Playing --------------------------------------------------------

    private fun play(i: Int) {
        val game = games.getOrNull(i) ?: return shelf.returned()
        remember()
        // These emulators draw on both screens.
        val both = game.system.id in setOf("nds", "3ds")
        if (!both) second.beside()
        val problem = Emulators.play(this, game)
        if (problem == null) {
            playing = true
            if (both) second.close()
        } else {
            second.alone(); second.start(); shelf.returned()
            if (Emulators.choices(this, game.system.id).isEmpty()) missing(game.system.name) else toast(problem)
        }
    }

    override fun onResume() {
        super.onResume()
        shelf.onResume()
        if (playing) { playing = false; shelf.returned() }
        second.start()
        Store.front = this
        Updater.look(this, false) { v -> if (v != null && Store.front === this && busy.visibility != View.VISIBLE) update(v) }
    }

    override fun onPause() {
        remember()
        Store.front = null
        shelf.onPause()
        super.onPause()
    }

    override fun onStop() {
        second.stop()
        // Home was pressed: the second screen goes too. In a game it stays.
        if (!playing) second.close()
        super.onStop()
    }

    override fun onDestroy() { second.stop(); second.close(); worker.shutdownNow(); super.onDestroy() }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) return
        if (android.os.Build.VERSION.SDK_INT >= 30) window.insetsController?.apply {
            hide(WindowInsets.Type.systemBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else @Suppress("DEPRECATION") run { window.decorView.systemUiVisibility = 5894 }
    }

    // ---- Buttons --------------------------------------------------------

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val first = e.repeatCount == 0
        // The emulator never came up: any button takes the shelf back.
        if (stage == Shelf.Stage.INSIDE) { if (first) { playing = false; second.start(); shelf.returned() }; return true }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> shelf.move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> shelf.move(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (first) press()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first && system != null) {
                if (stage == Shelf.Stage.BROWSING) lobby() else shelf.back()
            }
            KeyEvent.KEYCODE_BUTTON_L1 -> system(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> system(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> letter(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> letter(1)
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> if (first) menu()
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if (first) QuickPanel(this, second).show()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) (system ?: systems.getOrNull(front))?.let(::emulator)
            else -> return super.onKeyDown(code, e)
        }
        return true
    }

    private fun press() {
        if (busy.visibility == View.VISIBLE) return
        if (library.isEmpty()) pick(ROMS)
        else if (system == null) systems.getOrNull(front)?.let(::enter)
        else shelf.press()
    }

    /** L1 and R1: the next console, or its games when a shelf is out. */
    private fun system(by: Int) {
        if (systems.isEmpty()) return
        if (system == null) { shelf.move(by); return }
        if (stage != Shelf.Stage.BROWSING || systems.size < 2) return
        remember()
        enter(systems[Math.floorMod(systems.indexOf(system) + by, systems.size)])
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
        val at = system ?: systems.getOrNull(front)
        val menu = GlassMenu(this, "FITA")
        games.getOrNull(index)?.let { g -> menu.row("Guide", if (GuideShelf(this, g).any()) "Kept" else "Find One") {
            if (!second.on || second.other() == null || !SecondView.guide()) GuideDialog(this, g).show()
        } }
        menu.row("Get Apps") { AppsWindow(this).show() }
        menu.row("Quick Settings", "L3") { QuickPanel(this, second).show() }
        if (at != null) menu.row("Emulator for ${at.name}", Emulators.chosen(this, at.id)?.name ?: "None") { emulator(at) }
        if (second.other() != null) menu.row("Second Screen", if (second.on) "On" else "Off") { second.on = !second.on }
        menu.row("Scan for Games") { if (roms() == null) pick(ROMS) else scan() }
        menu.row("ROM Folder", name(roms())) { pick(ROMS) }
        menu.row("Artwork Folder", name(media())) { pick(MEDIA) }
        val capy = prefs.getBoolean("capy", true)
        menu.row("Capybara on the Shelf", if (capy) "On" else "Off") { prefs.edit().putBoolean("capy", !capy).apply(); shelf.capy(!capy) }
        menu.row("Check for a New FITA", packageManager.getPackageInfo(packageName, 0).versionName) {
            toast("Looking…")
            Updater.look(this, true) { v -> if (v != null) update(v) else toast("There is no newer FITA to get.") }
        }
        menu.row("Credits") { credits() }
        menu.open()
    }

    private fun update(version: String) {
        GlassMenu(this, "A new FITA is here", "Version $version. Your games, folders and guides stay as they are.", R.drawable.capy_excited)
            .row("Get It") {
                val self = Updater.self(this)
                busyTitle.text = "Getting the new FITA…"; busyLine.text = ""; busy.visibility = View.VISIBLE
                Store.onChange = { Store.state(self)?.let { s -> busyLine.text = s.says; if (!s.busy) { busy.visibility = View.GONE; Store.onChange = null; toast(s.says) } } }
                Store.get(this, self)
            }
            .row("Not Now") {}
            .open()
    }

    private fun credits() {
        GlassMenu(this, "Credits", "FITA is made by Diego Mussi, with ChatGPT and Claude.\n\n" +
            "Cartridge art for Game Boy, Game Boy Color, Game Boy Advance, NES, Super Nintendo, Mega Drive, Master System, Game Gear, PC Engine, Lynx, " +
            "Neo Geo Pocket and WonderSwan: slot. for Android by Baggio94, a port of slot. by Brandon Kowalski, with artwork by Markus. GPL-3.0.\n\n" +
            "Get Apps lists the Obtainium Emulation Pack by RJNY and others, public domain. Each app belongs to its makers.\n\nSome console photos: Evan Amos, public domain.\n\nConsole names and designs belong to their makers. FITA isn't connected with them.", R.drawable.capy_wink)
            .row("FITA on GitHub", "Source and licences") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Dmussi/FITA"))) } }
            .row("Close") {}
            .open(1)
    }

    private fun emulator(system: GameSystem) {
        val all = Emulators.choices(this, system.id)
        if (all.isEmpty()) return missing(system.name)
        val now = Emulators.chosen(this, system.id)?.id
        val menu = GlassMenu(this, system.name, "What plays every ${system.name} game.", R.drawable.capy_thinking)
        for (c in all) menu.row(c.name, if (c.id == now) "Current" else null) { Emulators.choose(this, system.id, c.id) }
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
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), what) }
            .onFailure { toast("This device has no folder picker.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(what: Int, result: Int, data: Intent?) {
        val tree = data?.data
        if (result != RESULT_OK || tree == null) return
        runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit().putString(if (what == ROMS) "roms" else "media", tree.toString()).apply()
        if (what == MEDIA) asked = true
        if (roms() != null) scan()
    }

    private var asked = false
    /** Games but no artwork folder yet: asked once, right after the first scan. */
    private fun artwork() {
        if (asked) return
        asked = true
        GlassMenu(this, "Add your artwork?", "Choose your ES-DE folder, or the downloaded_media folder inside it. Covers, screenshots and descriptions go on the boxes and the second screen.", R.drawable.capy_excited)
            .row("Choose the Folder") { pick(MEDIA) }
            .row("Not Now") {}
            .open()
    }

    private var scans = 0
    private fun scan() {
        val from = roms() ?: return
        val art = media()
        val mine = ++scans
        welcome.visibility = View.GONE
        busyTitle.text = if (library.isEmpty()) "Looking for games…" else "Reading your folders…"
        busyLine.text = "This can take a minute on a big card."
        busy.visibility = View.VISIBLE
        worker.execute {
            val found = runCatching {
                Library.scan(this, from, art) { system, games ->
                    runOnUiThread { if (mine == scans) busyLine.text = if (games == 0) system else "$system  ·  $games ${if (games == 1) "game" else "games"} so far" }
                }
            }
            found.onSuccess { Library.keep(this, it) }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                busy.visibility = View.GONE
                found.onSuccess { show(it); if (it.isNotEmpty() && media() == null) artwork(); toast("${it.size} ${if (it.size == 1) "game" else "games"}") }
                    .onFailure { show(library); toast("The ROM folder can't be read. Choose it again.") }
            }
        }
    }

    private companion object { const val ROMS = 1; const val MEDIA = 2 }
}
