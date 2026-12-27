package app.mussi.fita

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mussi.fita.core.Club
import app.mussi.fita.core.Played
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.Executors

/**
 * This month's games of the Retro Handhelds Discord's game club, GotX. A
 * robot reads them off the club's own post every day and keeps them on the
 * community branch of FITA's repository (tools/gotx).
 */
object Community {
    class Pick(val kind: String, val label: String, val title: String, val consoles: List<String>, val hours: Int)
    class Month(/** "2026-12" */ val id: String, val name: String, val theme: String, val post: String, val discord: String, val picks: List<Pick>)

    private const val FROM = "https://raw.githubusercontent.com/Dmussi/FITA/community/gotx.json"
    private const val ABOUT = "https://retrohandhelds.gg/gotx-what-is-it/"
    private const val DISCORD = "https://discord.gg/retrohandhelds"
    private fun file(c: Context) = File(c.filesDir, "gotx.json")

    private fun read(text: String): Month? = runCatching {
        val o = JSONObject(text)
        // Only the club's own places: the file can't send anyone elsewhere.
        fun web(name: String, usual: String) = o.optString(name).takeIf { a -> Uri.parse(a).let { it.scheme == "https" && it.host in setOf("retrohandhelds.gg", "www.retrohandhelds.gg", "discord.gg", "discord.com") } } ?: usual
        val picks = o.getJSONArray("picks").let { a -> (0 until minOf(a.length(), 40)).map { a.getJSONObject(it) } }.map { p ->
            Pick(p.optString("kind"), p.optString("label").take(40), p.getString("title").take(90), p.optJSONArray("consoles")?.let { c -> (0 until c.length()).map { c.getString(it) } }.orEmpty(), p.optInt("hours"))
        }
        val month = runCatching { YearMonth.parse(o.optString("month")).let { "${it.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.ENGLISH)} ${it.year}" } }.getOrDefault("This month")
        Month(o.optString("month"), month, o.optString("headline").take(90), web("article", ABOUT), web("discord", DISCORD), picks).takeIf { picks.isNotEmpty() }
    }.getOrNull()

    /** The list as it is here. */
    fun kept(c: Context): Month? = file(c).let { if (it.isFile) read(it.readText()) else null }

    /** Never on the main thread. What is here already when it is new enough or there is no internet. */
    fun month(c: Context): Month? {
        val f = file(c)
        if (!f.isFile || System.currentTimeMillis() - f.lastModified() !in 0..3 * 3_600_000L) runCatching {
            val b = Store.bytes(FROM, 1 shl 18)
            if (read(b.toString(Charsets.UTF_8)) != null) { val next = File(c.filesDir, "gotx.new"); next.writeBytes(b); next.renameTo(f) }
        }
        return kept(c)
    }
}

/** The pages beside the shelf: how much the player played, where they are with their games, what the club is playing, and the device's other apps. */
class ProfileWindow(private val activity: Activity, private val library: List<Game>, private val plays: Plays, private val marks: Marks, private var tab: Tab = Tab.YOU, private val go: (Game) -> Unit) :
    GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    enum class Tab(val label: String) { YOU("Profile"), GAMES("My Games"), COMMUNITY("Community"), APPS("Apps") }

    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val prefs = activity.getSharedPreferences("fita", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val face = ImageView(activity)
    private val name = Glass.text(activity, 22f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val line = Glass.text(activity, 13f, Glass.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val tabs = LinearLayout(activity)
    private val body = FrameLayout(activity)
    private val hint = Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(3)) }

    /** The rows of the page: what A and X do on each. */
    private class Row(val view: View, val more: (() -> Unit)? = null, val act: () -> Unit)
    private var rows: List<Row> = emptyList()
    private var lit = 0
    private var scroll: ScrollView? = null
    private var mark = Mark.PLAYING
    private var month: Community.Month? = null
    private var asked = false
    private var score: Pair<Int, Int>? = null

    init {
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(8))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(face.apply { setOnClickListener { edit() } }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(12) })
                addView(LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(line); setOnClickListener { edit() }
                    // Five pages leave no room for it on a narrow screen.
                    if (activity.resources.displayMetrics.widthPixels < dp(600)) { name.visibility = View.GONE; line.visibility = View.GONE } }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(tabs.apply { background = Glass.panel(activity, 18); setPadding(dp(4), dp(4), dp(4), dp(4)) })
                
            })
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
            addView(hint)
        }, ViewGroup.LayoutParams(-1, -1))
        setOnDismissListener { worker.shutdownNow() }
        who(); page()
        if (Trophies.player(activity) != null) later({ Trophies.score(activity) }) { s -> if (s != null) { score = s; if (tab == Tab.YOU) page() } }
    }

    /** Off the main thread, then back on it while the window is open. */
    private fun <T> later(what: () -> T, then: (T) -> Unit) { runCatching { worker.execute { val r = runCatching(what).getOrNull(); activity.runOnUiThread { @Suppress("UNCHECKED_CAST") if (!worker.isShutdown) then(r as T) } } } }

    // ---- Who ---------------------------------------------------------------

    private fun who() {
        face.setImageResource(FACES[prefs.getInt("player face", 0).coerceIn(FACES.indices)])
        name.text = prefs.getString("player name", null) ?: Trophies.player(activity) ?: "Player"
        val most = library.groupBy { it.system }.mapValues { (_, g) -> g.sumOf { plays.of(it)?.seconds ?: 0 } }.maxByOrNull { it.value }?.takeIf { it.value >= 60 }
        line.text = if (most == null) "${library.size} games on the shelf" else "Plays ${most.key.name} the most"
    }
    private fun edit() {
        GlassMenu(activity, "Your Profile", "Only on this device.", FACES[prefs.getInt("player face", 0).coerceIn(FACES.indices)])
            .row("Name", name.text.toString()) { GlassAsk(activity, "Your Name", "It's shown on your profile.", "Name", start = prefs.getString("player name", "").orEmpty()) { prefs.edit().putString("player name", it.trim().replace(Regex("\\s+"), " ").take(20)).apply(); who() }.show() }
            .row("Another Face") { prefs.edit().putInt("player face", (prefs.getInt("player face", 0) + 1) % FACES.size).apply(); who(); edit() }
            .row("Done") {}.open()
    }

    // ---- The pages ----------------------------------------------------------

    private fun page() {
        tabs.removeAllViews()
        // The shelf is the first of them: these are the home screen's pages.
        for (t in listOf(null) + Tab.entries) tabs.addView(pill(activity, t, t == tab) { if (t == null) dismiss() else to(t) })
        body.removeAllViews(); rows = emptyList(); scroll = null; wide = 1
        when (tab) { Tab.YOU -> you(); Tab.GAMES -> games(); Tab.COMMUNITY -> community(); Tab.APPS -> apps() }
        light(lit)
        hint.text = "L1  R1  Pages     " + when (tab) { Tab.YOU -> "Y  Edit"; Tab.GAMES -> "◀ ▶  Lists     A  Go to the game     X  Change"; Tab.COMMUNITY -> "A  Open" + if (rows.any { it.more != null }) "     X  Status" else ""; Tab.APPS -> "A  Open     X  Pin and More" } + "     B  Close"
    }
    private fun to(t: Tab) { if (t != tab) { tab = t; lit = 0; Sounds.play(Sounds.Of.TICK); page() } }

    private fun card(title: String, inside: View) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(18), dp(14), dp(18), dp(12))
        addView(Glass.text(activity, 16f, bold = true).apply { text = title; setPadding(0, 0, 0, dp(8)); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }); addView(inside, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    private fun rolls(column: View) = ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; addView(column) }.also { scroll = it }

    /** A game or a pick: its box, its name, what there is to say, and something at the end. */
    private fun row(game: Game?, title: String, about: String, end: String, bright: Boolean, more: (() -> Unit)?, act: () -> Unit): Row {
        val box = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        if (game != null) later({ listOf("covers", "titlescreens", "screenshots").firstNotNullOfOrNull { Art.load(activity, game.art[it], 160) } }) { b -> if (b != null) box.setImageBitmap(b) else box.setImageResource(R.drawable.capy_happy) }
        else { box.setImageResource(R.drawable.capy_thinking); box.alpha = .55f }
        val v = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(7), dp(12), dp(7)); background = Glass.pill(activity, false)
            addView(box, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(12) })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Glass.text(activity, 16f, bold = true).apply { text = title; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = about; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (end.isNotEmpty()) addView(Glass.text(activity, 14f, if (bright) Glass.MINT else Glass.MUTED, bold = bright).apply { text = end; setPadding(dp(10), 0, 0, 0) })
        }
        return Row(v, more, act).also { r -> v.setOnClickListener { light(rows.indexOf(r)); act() }; if (more != null) v.setOnLongClickListener { light(rows.indexOf(r)); more(); true } }
    }
    private fun list(all: List<Row>): LinearLayout { rows = all; return LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; for (r in all) addView(r.view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }) } }
    private fun light(at: Int) {
        if (rows.isEmpty()) return
        lit = at.coerceIn(0, rows.size - 1)
        for ((i, r) in rows.withIndex()) r.view.background = Glass.pill(activity, i == lit)
        val v = rows[lit].view; scroll?.let { s -> s.post { s.smoothScrollTo(0, v.top + (if (wide > 1) (v.parent as? View)?.top ?: 0 else 0) - (s.height - v.height) / 2) } }
    }
    private fun leave(game: Game) { dismiss(); go(game) }

    private fun you() {
        val (now, best) = plays.streaks()
        val played = library.count { (plays.of(it)?.seconds ?: 0) >= 60 }
        val facts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun fact(what: String, value: String) = facts.addView(LinearLayout(activity).apply {
            setPadding(0, dp(4), 0, dp(4)); addView(Glass.text(activity, 15f, Glass.MUTED).apply { text = what }, LinearLayout.LayoutParams(0, -2, 1f)); addView(Glass.text(activity, 15f, bold = true).apply { text = value })
        })
        fun days(n: Int) = "$n ${if (n == 1) "day" else "days"}"
        fact("Play time", Played.time(plays.total()).ifEmpty { "Nothing yet" }); fact("Games played", "$played of ${library.size}")
        fact("Streak", days(now)); fact("Best streak", days(best))
        fact("Beaten", "${library.count { marks.of(it).let { m -> m == Mark.BEATEN || m == Mark.COMPLETED } }}")
        val won = Rewards.badges(activity)
        if (won.isNotEmpty()) { facts.addView(Glass.text(activity, 15f, Glass.MUTED).apply { text = "Club badges"; setPadding(0, dp(4), 0, dp(4)) })
            for (some in won.entries.take(24).chunked(5)) facts.addView(LinearLayout(activity).apply { for ((m, picture) in some) addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; addView(ImageView(activity).apply { setImageResource(picture) }, LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(Glass.text(activity, 11f, Glass.MUTED).apply { text = runCatching { YearMonth.parse(m).month.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.ENGLISH) }.getOrDefault("") })
            }, LinearLayout.LayoutParams(dp(52), -2)) }) }
        fact("Cappy", "Level ${PetHome.load(activity).level}")
        if (Trophies.player(activity) != null) score?.let { (p, r) -> fact("RetroAchievements", "%,d points".format(p)); if (r > 0) fact("Rank", "#%,d".format(r)) } ?: fact("RetroAchievements", "…")
        val top = library.mapNotNull { g -> plays.of(g)?.let { g to it } }.filter { it.second.seconds >= 60 }.sortedByDescending { it.second.seconds }.take(20)
        val most = if (top.isEmpty()) Glass.text(activity, 15f, Glass.MUTED).apply { text = "Play something from FITA and it shows up here."; setLineSpacing(0f, 1.2f) }
            else rolls(list(top.map { (g, r) -> row(g, g.title, "${g.system.name}  ·  ${r.times} ${if (r.times == 1) "time" else "times"}", Played.time(r.seconds), true, null) { leave(g) } }))
        val week = Played.time((0..6).sumOf { plays.day(plays.today() - it) })
        body.addView(LinearLayout(activity).apply {
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(card("So Far", ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; addView(facts) }), LinearLayout.LayoutParams(-1, 0, 1.15f).apply { bottomMargin = dp(12) })
                addView(card("This Week" + if (week.isEmpty()) "" else "  ·  $week", Week()), LinearLayout.LayoutParams(-1, 0, 1f))
            }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(12) })
            addView(card("Most Played", most), LinearLayout.LayoutParams(0, -1, 1.15f))
        }, FrameLayout.LayoutParams(-1, -1))
    }

    /** The last seven days. */
    private inner class Week : View(activity) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        override fun onDraw(c: Canvas) {
            val days = (6 downTo 0).map { plays.today() - it }; val most = maxOf(3600L, days.maxOf(plays::day))
            val one = width / 7f; val foot = dp(20).toFloat(); val head = dp(18).toFloat(); val room = maxOf(1f, height - foot - head)
            for ((i, d) in days.withIndex()) {
                val x = one * (i + .5f); val s = plays.day(d); val h = maxOf(dp(3).toFloat(), room * s / most)
                pen.color = if (s == 0L) Color.argb(50, 255, 255, 255) else if (d == plays.today()) Glass.MINT else Color.argb(150, 139, 233, 180)
                c.drawRoundRect(x - one * .28f, head + room - h, x + one * .28f, head + room, dp(5).toFloat(), dp(5).toFloat(), pen)
                pen.color = Glass.MUTED; pen.textSize = dp(12).toFloat()
                c.drawText(LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), x, height - dp(4).toFloat(), pen)
                // Short, and never wider than its day.
                val t = Played.time(s).replace(" min", "m").replace(" h", "h"); if (t.isNotEmpty()) { pen.measureText(t).let { if (it > one * .96f) pen.textSize *= one * .96f / it }; pen.color = Glass.INK; c.drawText(t, x, head + room - h - dp(4), pen) }
            }
        }
    }

    private fun games() {
        val by = library.groupBy(marks::of)
        val chips = LinearLayout(activity)
        for (m in Mark.entries) chips.addView(Glass.text(activity, 14f, if (m == mark) Glass.INK else Glass.MUTED, bold = m == mark).apply {
            text = "${m.label}  ${by[m]?.size ?: 0}"; gravity = Gravity.CENTER; maxLines = 1; setPadding(dp(6), dp(9), dp(6), dp(9)); background = Glass.pill(activity, m == mark); setOnClickListener { mark = m; lit = 0; page() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val mine = by[mark].orEmpty().sortedByDescending { plays.of(it)?.last ?: 0 }
        val inside: View = if (mine.isEmpty()) Glass.text(activity, 15f, Glass.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f); text = EMPTY.getValue(mark) }
            // More than anyone scrolls through would only make it slow.
            else rolls(list(mine.take(200).map { g -> row(g, g.title, g.system.name, Played.time(plays.of(g)?.seconds ?: 0), true, { status(g) }) { leave(g) } }))
        body.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(14), dp(12), dp(14), dp(10))
            addView(chips, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }); addView(inside, LinearLayout.LayoutParams(-1, 0, 1f))
        }, FrameLayout.LayoutParams(-1, -1))
    }
    private fun status(game: Game) = pick(activity, marks, game) { page() }

    private fun community() {
        val m = month
        if (m == null) {
            if (!asked) { asked = true; later({ Community.month(activity) }) { got -> month = got; if (tab == Tab.COMMUNITY) { lit = 0; page() } } ; note("Asking what the club is playing…") }
            else { asked = false; note("The club's list can't be reached.\nIs there internet? Open this page again to try.") }
            return
        }
        val games = m.picks.map { it to Club.mine(library, it.title, it.consoles, { g: Game -> g.system.id }, { g -> g.title }) }
        val here = games.count { it.second != null }
        val all = games.map { (p, g) ->
            val done = g?.let(marks::of)
            val kind = when (p.kind) { "GotM" -> "Game of the Month"; "GotQ" -> "Game of the Quarter"; "GotW" -> "Short game"; else -> p.kind }
            val about = listOf(kind + if (p.label.isEmpty()) "" else " (${p.label})", p.consoles.joinToString(", "), if (p.hours > 0) "about ${p.hours} h" else if (p.kind == "GotW") "under 2 h" else "").filter { it.isNotEmpty() }.joinToString("  ·  ")
            row(g, p.title, about, if (g == null) "Not here yet" else if (done == Mark.BEATEN || done == Mark.COMPLETED) "✓ ${done.label}" else done?.label ?: "On your shelf", g != null, g?.let { { status(it) } }) { if (g != null) leave(g) else open(m.post) }
        } + link("Read This Month's Post", "Why these games, and how to join in") { open(m.post) } + link("Join the Retro Handhelds Discord", "Play along, talk about it and vote for the next ones") { open(m.discord) }
        body.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(14), dp(12), dp(14), dp(10))
            addView(Glass.text(activity, 17f, bold = true).apply { text = "${m.name}  ·  ${m.theme}"; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(8), 0, dp(8), 0) })
            addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = "GotX, the game club of the Retro Handhelds Discord. $here of ${games.size} on your shelf."; setPadding(dp(8), dp(3), dp(8), dp(4)) })
            addView(Glass.text(activity, 14f, Glass.MINT, bold = true).apply { text = if (m.id in Rewards.badges(activity)) "This month's badge is yours! Beat more of them for silver and gold, and coins for Cappy." else "Cappy's challenge: beat one of them for this month's badge and coins for her."; setPadding(dp(8), 0, dp(8), dp(10)) })
            addView(rolls(list(all)), LinearLayout.LayoutParams(-1, 0, 1f))
        }, FrameLayout.LayoutParams(-1, -1))
    }
    // ---- The device's apps -------------------------------------------------

    /** How many stand side by side; 1 on the pages that are lists. */
    private var wide = 1
    private var looked = false
    private fun apps() {
        val all = DeviceApps.kept
        // Something may have been installed since.
        if (!looked) { looked = true; later({ DeviceApps.all(activity) }) { new -> if (new != null && tab == Tab.APPS && new.map { it.id + it.name } != all?.map { it.id + it.name }) page() } }
        if (all == null) return note("Looking for your apps…")
        if (all.isEmpty()) return note("There are no other apps here.")
        val room = activity.resources.displayMetrics.widthPixels - dp(68); val n = (room / dp(108)).coerceIn(3, 9)
        rows = DeviceApps.sorted(activity, all).map(::tile); wide = n
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            for (some in rows.chunked(n)) addView(LinearLayout(activity).apply { weightSum = n.toFloat(); for (r in some) addView(r.view, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }) }, LinearLayout.LayoutParams(-1, -2))
        }
        body.addView(LinearLayout(activity).apply { background = Glass.panel(activity); setPadding(dp(14), dp(12), dp(14), dp(10)); addView(rolls(column), LinearLayout.LayoutParams(-1, -1)) }, FrameLayout.LayoutParams(-1, -1))
    }
    private fun tile(app: DeviceApps.App): Row {
        val face = ImageView(activity)
        DeviceApps.icon(app)?.let(face::setImageBitmap) ?: later({ DeviceApps.icon(activity, app, dp(54)) }) { b -> if (b != null) face.setImageBitmap(b) }
        val v = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), dp(10), dp(4), dp(9)); background = Glass.pill(activity, false)
            addView(face, LinearLayout.LayoutParams(dp(54), dp(54)))
            addView(Glass.text(activity, 12f).apply { text = (if (DeviceApps.pinned(activity, app)) "★ " else "") + app.name; gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(7), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
        }
        val open = { if (!DeviceApps.open(activity, app)) { android.widget.Toast.makeText(activity, "${app.name} can't be opened.", android.widget.Toast.LENGTH_LONG).show(); looked = false; page() } }
        val more = {
            val on = DeviceApps.pinned(activity, app)
            GlassMenu(activity, app.name).row("Open") { open() }.row(if (on) "Unpin" else "Pin to the Top") { DeviceApps.pin(activity, app, !on); page() }.row("App Info", "Uninstall") { DeviceApps.about(activity, app); looked = false }.row("Close") {}.open()
        }
        return Row(v, more, open).also { r -> v.setOnClickListener { light(rows.indexOf(r)); open() }; v.setOnLongClickListener { light(rows.indexOf(r)); more(); true } }
    }
    /** Up and down in the tiles. The last line can be short. */
    private fun line(by: Int, first: Boolean) {
        val to = lit + by * wide; val last = rows.size - 1
        light(when { to in rows.indices -> to; by > 0 && lit / wide < last / wide -> last; !first -> lit; by > 0 -> lit % wide; else -> (last / wide * wide + lit % wide).let { if (it > last) it - wide else it } })
    }

    private fun note(what: String) { body.addView(Glass.text(activity, 16f, Glass.MUTED).apply { text = what; gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f); background = Glass.panel(activity) }, FrameLayout.LayoutParams(-1, -1)) }
    private fun link(title: String, about: String, act: () -> Unit) = row(null, title, about, "↗", false, null, act)
    private fun open(address: String) { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        fun turn(by: Int) { val t = Tab.entries.getOrNull(tab.ordinal + by); if (t == null) { Sounds.play(Sounds.Of.TICK); dismiss() } else to(t) }
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) if (wide > 1) line(-1, first) else light(Glass.step(lit, -1, rows.size, first))
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) if (wide > 1) line(1, first) else light(Glass.step(lit, 1, rows.size, first))
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (wide > 1) { if (down) light(Glass.step(lit, if (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1, rows.size, first)) } else if (first && tab == Tab.GAMES) { mark = Mark.entries[Math.floorMod(mark.ordinal + if (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1, Mark.entries.size)]; lit = 0; page() }
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first) turn(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first) turn(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) rows.getOrNull(lit)?.act?.invoke()
            KeyEvent.KEYCODE_BUTTON_X -> if (!down) rows.getOrNull(lit)?.more?.invoke()
            KeyEvent.KEYCODE_BUTTON_Y -> if (!down && tab != Tab.APPS) edit()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return false
        }
        return true
    }

    companion object {
        /** One of the home screen's pages; null is the shelf itself. */
        fun pill(activity: Activity, tab: Tab?, on: Boolean, act: () -> Unit) = Glass.text(activity, 14f, if (on) Glass.INK else Glass.MUTED, bold = on).apply {
            val dp = { v: Int -> Glass.dp(activity, v) }
            text = tab?.label ?: "Shelf"; gravity = Gravity.CENTER; maxLines = 1; val side = dp(if (activity.resources.displayMetrics.widthPixels < dp(600)) 7 else 11); setPadding(side, dp(7), side, dp(7)); background = Glass.pill(activity, on)
            isFocusable = false; setOnClickListener { act() }
        }
        private val FACES = intArrayOf(R.drawable.capy_happy, R.drawable.capy_wink, R.drawable.capy_excited, R.drawable.capy_laughing, R.drawable.capy_neutral, R.drawable.capy_surprised, R.drawable.capy_thinking, R.drawable.capy_sleeping)
        private val EMPTY = mapOf(
            Mark.PLAYING to "Nothing right now.\nA game you play for half an hour shows up here by itself.", Mark.BACKLOG to "Games you want to play some day.\nOpen the menu on a game and choose Status.",
            Mark.BEATEN to "Reached the end of one? Open the menu on it and choose Status.", Mark.COMPLETED to "For games you did everything in.", Mark.DROPPED to "Not every game is for everyone. They go here.")

        /** Where the player is with [game]. */
        fun pick(activity: Activity, marks: Marks, game: Game, then: () -> Unit) {
            val now = marks.of(game)
            val menu = GlassMenu(activity, game.title, "Where are you with it?")
            for (m in Mark.entries) menu.row(if (m == now) "✓  ${m.label}" else m.label) {
                marks.set(game, m); then()
                val won = if (m == Mark.BEATEN || m == Mark.COMPLETED) Rewards.beaten(activity, game) else null
                if (won != null) { Sounds.play(Sounds.Of.COIN); GlassMenu(activity, "You beat a game of the month!", "${game.title} is done." + " This is your badge for ${won.month}. Cappy gets ${won.coins} coins, and a gold medal to wear: they wait in her room.", won.badge).row("Hooray!") {}.open() }
            }
            menu.row("No Status") { marks.set(game, null); then() }
            menu.open(now?.ordinal ?: 0)
        }
    }
}
