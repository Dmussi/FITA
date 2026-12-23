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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.mussi.fita.core.Shelf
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
            setPadding(dp(16), dp(9), dp(16), dp(9))
            addView(systemText); addView(countText)
        }
        titleText = Glass.text(this, 24f, bold = true).apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(dp(6).toFloat(), 0f, dp(1).toFloat(), 0xB0000000.toInt())
        }
        hints = Glass.text(this, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0); setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xB0000000.toInt()) }
        foot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), dp(16)); addView(titleText); addView(hints) }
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

        shelf.onChange = { i, s -> index = i.coerceAtLeast(0); stage = s; label() }
        shelf.onPlay = ::play
        show(Library.kept(this))
        if (games.isEmpty() && roms() != null) scan()
    }

    private fun roms(): Uri? = prefs.getString("roms", null)?.let(Uri::parse)
    private fun media(): Uri? = prefs.getString("media", null)?.let(Uri::parse)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun show(list: List<Game>) {
        val was = games.getOrNull(index)?.id ?: prefs.getString("last", null)
        games = list
        index = list.indexOfFirst { it.id == was }.coerceAtLeast(0)
        shelf.show(list, index)
        welcome(if (list.isNotEmpty()) null else if (roms() == null) "Welcome to FITA" to "Press A to choose your ROMs folder."
            else "No games found" to "Press A to choose another folder. FITA looks for system folders inside it, like gba, snes and psx.")
        label()
    }

    private fun welcome(says: Pair<String, String>?) {
        welcome.removeAllViews()
        welcome.visibility = if (says == null) View.GONE else View.VISIBLE
        val (title, body) = says ?: return
        welcome.addView(Glass.text(this, 24f, bold = true).apply { text = title; gravity = Gravity.CENTER })
        welcome.addView(Glass.text(this, 15f, Glass.MUTED).apply { text = body; gravity = Gravity.CENTER; maxWidth = Glass.dp(context, 380); setPadding(0, Glass.dp(context, 10), 0, 0); setLineSpacing(0f, 1.2f) })
        welcome.setOnClickListener { pick(ROMS) }
    }

    private fun label() {
        val g = games.getOrNull(index)
        val of = g?.let { games.count { o -> o.system === it.system } } ?: 0
        val at = g?.let { index - games.indexOfFirst { o -> o.system === it.system } + 1 } ?: 0
        systemText.text = g?.system?.name ?: "FITA"
        countText.text = if (g == null) "" else "$at of $of"
        titleText.text = g?.title.orEmpty()
        hints.text = when {
            g == null -> "START  Menu"
            stage == Shelf.Stage.BROWSING || stage == Shelf.Stage.CLOSING -> "L1 R1  System     L2 R2  Letter     START  Menu     A  Open"
            else -> "A  Play     B  Put back"
        }
        val away = stage == Shelf.Stage.INSERTING || stage == Shelf.Stage.INSIDE
        foot.animate().alpha(if (away) 0f else 1f).setDuration(180).start()
    }

    // ---- Playing --------------------------------------------------------

    private fun play(i: Int) {
        val game = games.getOrNull(i) ?: return shelf.returned()
        prefs.edit().putString("last", game.id).apply()
        val problem = Emulators.play(this, game)
        if (problem == null) playing = true else { shelf.returned(); toast(problem) }
    }

    override fun onResume() {
        super.onResume()
        shelf.onResume()
        if (playing) { playing = false; shelf.returned() }
    }

    override fun onPause() {
        games.getOrNull(index)?.let { prefs.edit().putString("last", it.id).apply() }
        shelf.onPause()
        super.onPause()
    }

    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }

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
        if (stage == Shelf.Stage.INSIDE) { if (first) { playing = false; shelf.returned() }; return true }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> shelf.move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> shelf.move(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (first) { if (games.isEmpty()) pick(ROMS) else shelf.press() }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (first) shelf.back()
            KeyEvent.KEYCODE_BUTTON_L1 -> system(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> system(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> letter(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> letter(1)
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> if (first) menu()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) games.getOrNull(index)?.let(::emulator)
            else -> return super.onKeyDown(code, e)
        }
        return true
    }

    private fun system(by: Int) {
        val now = games.getOrNull(index)?.system ?: return
        val starts = games.indices.filter { it == 0 || games[it].system !== games[it - 1].system }
        val at = starts.indexOfFirst { games[it].system === now }
        shelf.go(starts[Math.floorMod(at + by, starts.size)])
    }

    private fun letter(by: Int) {
        val now = games.getOrNull(index) ?: return
        fun of(i: Int) = games[i].system.id to Titles.letter(games[i].title)
        val starts = games.indices.filter { it == 0 || of(it) != of(it - 1) }
        val at = starts.indexOfLast { it <= games.indexOf(now) }
        shelf.go(starts[(at + by).coerceIn(starts.indices)])
    }

    // ---- Menus ----------------------------------------------------------

    private fun name(uri: Uri?) = uri?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringAfter(':') }.getOrNull() } ?: "Not set"

    private fun menu() {
        val game = games.getOrNull(index)
        val menu = GlassMenu(this, "FITA")
        if (game != null) menu.row("Emulator for ${game.system.name}", Emulators.chosen(this, game.system.id)?.name ?: "None") { emulator(game) }
        menu.row("Scan for Games") { if (roms() == null) pick(ROMS) else scan() }
        menu.row("ROM Folder", name(roms())) { pick(ROMS) }
        menu.row("Artwork Folder", name(media())) { pick(MEDIA) }
        menu.open()
    }

    private fun emulator(game: Game) {
        val all = Emulators.choices(this, game.system.id)
        if (all.isEmpty()) return toast("No emulator for ${game.system.name} is installed.")
        val now = Emulators.chosen(this, game.system.id)?.id
        val menu = GlassMenu(this, game.system.name, "What plays every ${game.system.name} game.")
        for (c in all) menu.row(c.name, if (c.id == now) "Current" else null) { Emulators.choose(this, game.system.id, c.id) }
        menu.open(all.indexOfFirst { it.id == now })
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
        if (roms() != null) scan()
    }

    private var scans = 0
    private fun scan() {
        val from = roms() ?: return
        val art = media()
        val mine = ++scans
        toast("Looking for games…")
        worker.execute {
            val found = runCatching { Library.scan(this, from, art) }
            found.onSuccess { Library.keep(this, it) }
            runOnUiThread {
                if (isDestroyed || mine != scans) return@runOnUiThread
                found.onSuccess { show(it); toast("${it.size} ${if (it.size == 1) "game" else "games"}") }
                    .onFailure { toast("The ROM folder can't be read. Choose it again.") }
            }
        }
    }

    private companion object { const val ROMS = 1; const val MEDIA = 2 }
}
