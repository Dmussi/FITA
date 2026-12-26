package app.mussi.fita

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.Looks
import app.mussi.fita.core.Pet
import app.mussi.fita.core.Systems

/** Cappy shows a new player around: games, covers, emulators, accounts, the look, the buttons. */
class SetupWindow(private val activity: Activity, private val with: Host, from: Int, private val left: () -> Unit) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    /** What only the main screen can do. */
    interface Host {
        val library: List<Game>
        val roms: String?; val art: String?
        fun games(); fun artwork(); fun covers(); fun emulator(s: GameSystem); fun trophies(); fun romm(); fun saves(); fun looked(); fun savesSay(): String
        fun step(at: Int)
    }
    private class Row(val name: String, val value: String?, val strong: Boolean = false, val does: () -> Unit)
    private enum class Step(val pose: Pet.Pose) { HELLO(Pet.Pose.WAVE), GAMES(Pet.Pose.WONDER), ART(Pet.Pose.HUG), PLAY(Pet.Pose.GAME), MORE(Pet.Pose.THUMB), LOOK(Pet.Pose.SUN), KEYS(Pet.Pose.HURRAY) }

    private val dp = { v: Int -> Glass.dp(activity, v) }
    private var step = Step.entries[from.coerceIn(Step.entries.indices)]
    private var lit = 0
    private var rows: List<Row> = emptyList()
    /** What is being read right now. */
    private var news = ""

    private val room = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setColorFilter(Color.argb(110, 8, 10, 28)) }
    private val capy = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_END }
    private val title = Glass.text(activity, 24f, bold = true)
    private val words = Glass.text(activity, 15f).apply { setLineSpacing(0f, 1.25f); setPadding(0, dp(10), 0, 0) }
    private val state = Glass.text(activity, 14f, Glass.MINT, bold = true).apply { setPadding(0, dp(8), 0, 0) }
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false; addView(list) }
    private val dots = Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(26), dp(22), dp(26), dp(14))
            addView(title); addView(words); addView(state)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) }); addView(dots)
        }
        setContentView(FrameLayout(activity).apply {
            addView(room, FrameLayout.LayoutParams(-1, -1))
            addView(LinearLayout(activity).apply {
                setPadding(dp(18), dp(16), dp(24), dp(16)); gravity = Gravity.BOTTOM
                addView(capy, LinearLayout.LayoutParams(0, -1, .8f).apply { topMargin = dp(60) }); addView(card, LinearLayout.LayoutParams(0, -1, 1.2f))
            }, FrameLayout.LayoutParams(-1, -1))
        }, ViewGroup.LayoutParams(-1, -1))
        setCanceledOnTouchOutside(false)
        look(); to(step)
    }

    private fun look() = room.setImageBitmap(runCatching { Look.open(activity, false).use { BitmapFactory.decodeStream(it) } }.getOrNull())
    @Suppress("DEPRECATION") private fun pose(p: Pet.Pose) = capy.setImageBitmap(runCatching {
        val all = activity.assets.open("pet.webp").use { BitmapRegionDecoder.newInstance(it, false) }!!; val c = all.width / 4
        val x = p.ordinal % 4 * c; val y = p.ordinal / 4 * c; all.decodeRegion(Rect(x, y, x + c, y + c), null).also { all.recycle() }
    }.getOrNull())

    /** Something was read, chosen or signed in to. */
    fun refresh(news: String? = null) { if (news != null) this.news = news; if (isShowing) fill() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) fill() }

    private fun to(s: Step) { step = s; lit = 0; with.step(s.ordinal); pose(s.pose); fill(); scroll.scrollTo(0, 0) }
    private fun next() { Sounds.play(Sounds.Of.ENTER); if (step.ordinal + 1 < Step.entries.size) to(Step.entries[step.ordinal + 1]) else done() }
    private fun done() { with.step(-1); dismiss(); left() }

    private fun fill() {
        val games = with.library; val some = games.isNotEmpty(); var says = ""
        fun on(name: String = "Next") = Row(name, null, true, ::next)
        when (step) {
            Step.HELLO -> { title.text = "Hi, I'm Cappy!"; words.text = "Welcome to FITA, your shelf of game boxes. Let's set it up together. It only takes a few minutes, and you can change everything later."
                rows = listOf(on("Let's Go"), Row("Skip This", null) { done() }) }
            Step.GAMES -> { title.text = "Where are your games?"; words.text = "Choose the folder that has a folder for each system inside, like gba, snes and psx. If you use ES-DE, it's your ROMs folder."
                says = news.ifEmpty { if (some) "${games.size} ${if (games.size == 1) "game" else "games"} on ${games.map { it.system }.distinct().size} systems" else if (with.roms != null) "No games found there. Try the folder above it, or another one." else "" }
                val choose = Row("ROM Folder", with.roms ?: "Choose", !some) { with.games() }
                rows = if (some) listOf(on(), choose) else listOf(choose, on("I Don't Have Any Yet")) }
            Step.ART -> { title.text = "Dress up your boxes"; words.text = "If you have artwork from ES-DE, choose that folder. FITA can also find covers for you on the internet, free and without an account."
                val bare = Covers.missing(games).size; says = news
                rows = listOf(on(), Row("ES-DE Artwork Folder", with.art ?: "Choose") { with.artwork() }) + if (bare > 0) listOf(Row("Find Missing Covers", "$bare games") { with.covers() }) else emptyList() }
            Step.PLAY -> { title.text = "What plays your games?"; words.text = "FITA opens each game in an emulator on this device. Choose one for every system, or get one here."
                val all = if (some) games.map { it.system }.distinct() else listOf("gba", "snes", "n64", "psx", "nds").mapNotNull { Systems[it] }
                val ready = all.count { Emulators.chosen(activity, it.id) != null }; says = "$ready of ${all.size} systems are ready"
                rows = listOf(on()) + all.map { s -> val e = Emulators.chosen(activity, s.id); Row(s.name, e?.name ?: "Get One", e == null) { with.emulator(s) } } }
            Step.MORE -> { title.text = "A little more, if you like"; words.text = "None of this is needed. You'll find it later in Settings too."
                rows = listOf(on(), Row("RetroAchievements", Trophies.player(activity) ?: "Sign In") { with.trophies() }, Row("RomM Server", if (RommHome.on(activity)) RommHome.host(activity) else "Sign In") { with.romm() }, Row("Look After My Saves", with.savesSay()) { with.saves() }) }
            Step.LOOK -> { title.text = "Make it yours"; words.text = "Press A to change one."
                fun turn(does: () -> Unit): () -> Unit = { does(); Sounds.play(Sounds.Of.TICK); look(); with.looked(); fill() }
                val rooms = Looks.rooms.filter { it.id != "own" || Look.hasOwn(activity) }
                rows = listOf(on(), Row("Room", Look.room(activity).name, does = turn { Look.room(activity, rooms[(rooms.indexOf(Look.room(activity)) + 1) % rooms.size]) }),
                    Row("Shelf", Looks.woods[Look.woodAt(activity)].first, does = turn { Look.wood(activity, (Look.woodAt(activity) + 1) % Looks.woods.size) }),
                    Row("Color", Looks.colours[Look.colourAt(activity)].first, does = turn { Look.colour(activity, (Look.colourAt(activity) + 1) % Looks.colours.size) }),
                    Row("Sounds", if (Look.sounds(activity)) "On" else "Off", does = turn { Look.sounds(activity, !Look.sounds(activity)) })) }
            Step.KEYS -> { title.text = "You're ready!"; words.text = "A  Open and play   ·   B  Back   ·   X  Favorite\nY  Search   ·   Select  Emulator   ·   Start  Menu\nL1 R1  Next system   ·   L2 R2  Next letter\nL3  Quick Settings   ·   R3  Come and visit me!"
                rows = listOf(on("Start Playing"), Row("Go Back", null) { to(Step.LOOK) }) }
        }
        state.text = says; state.setTextColor(Glass.MINT); state.visibility = if (says.isEmpty()) View.GONE else View.VISIBLE
        dots.text = Step.entries.joinToString("  ") { if (it == step) "●" else "○" }
        lit = lit.coerceIn(0, rows.size - 1)
        list.removeAllViews()
        for ((i, r) in rows.withIndex()) list.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(Glass.text(activity, 16f, if (r.strong) Glass.MINT else Glass.INK, bold = r.strong).apply { text = r.name }, LinearLayout.LayoutParams(0, -2, 1f))
            if (r.value != null) addView(Glass.text(activity, 14f, if (r.strong) Glass.MINT else Glass.MUTED).apply { text = r.value; maxLines = 1; maxWidth = dp(190); ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
            setOnClickListener { lit = i; light(); r.does() }
        })
        light()
    }

    private fun light() {
        for (i in 0 until list.childCount) list.getChildAt(i).background = Glass.pill(activity, i == lit)
        val row = list.getChildAt(lit) ?: return
        scroll.post { scroll.smoothScrollTo(0, row.top - (scroll.height - row.height) / 2) }
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { lit = Glass.step(lit, -1, rows.size, first); light() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) { lit = Glass.step(lit, 1, rows.size, first); light() }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) rows.getOrNull(lit)?.does?.invoke()
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_R1 -> if (first) next()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_L1 -> if (!down && step != Step.HELLO) to(Step.entries[step.ordinal - 1])
            else -> return false
        }
        return true
    }
}
