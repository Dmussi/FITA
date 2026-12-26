package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import app.mussi.fita.core.Names
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * The player's RetroAchievements, only read. They are earned in the emulator,
 * signed in there. The key stays in FITA's own storage and goes to
 * retroachievements.org alone: never into a message, a log or a backup.
 */
object Trophies {
    /** Something to tell the player instead. */
    class Sorry(message: String) : Exception(message)

    const val KEYS = "https://retroachievements.org/settings"
    private fun prefs(context: Context) = context.getSharedPreferences("achievements", Context.MODE_PRIVATE)
    fun player(context: Context): String? = prefs(context).getString("user", null)
    fun has(game: Game) = game.system.id in Names.achievements

    fun leave(context: Context) { prefs(context).edit().clear().apply(); context.filesDir.listFiles { f -> f.name.startsWith("achievements-") }?.forEach { it.delete() } }

    private fun ask(user: String, key: String, what: String, more: String = ""): String {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8")
        val c = try { URL("https://retroachievements.org/API/$what.php?u=${e(user)}&y=${e(key)}$more").openConnection() as HttpURLConnection } catch (_: Exception) { throw Sorry("That key can't be right.") }
        try {
            c.connectTimeout = 12_000; c.readTimeout = 20_000; c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", "FITA")
            return when (val code = c.responseCode) {
                200 -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                401, 403 -> throw Sorry("RetroAchievements doesn't know that name and key.")
                429 -> throw Sorry("RetroAchievements is busy. Try again in a minute.")
                else -> throw Sorry("RetroAchievements answered $code.")
            }
            // Android's own messages can hold the whole address, and the key with it.
        } catch (s: Sorry) { throw s } catch (_: Exception) { throw Sorry("RetroAchievements can't be reached. Is there internet?") } finally { c.disconnect() }
    }

    /** Never on the main thread. The player's points, once the name and key work. */
    fun enter(context: Context, user: String, key: String): Int {
        val (name, points) = TrophyData.player(ask(user, key, "API_GetUserSummary", "&g=0&a=0")) ?: throw Sorry("RetroAchievements doesn't know that name and key.")
        prefs(context).edit().putString("user", name).putString("key", key).apply()
        return points
    }

    /** Never on the main thread. What the player unlocked in the last [minutes]; nothing signed out or offline. */
    fun recent(context: Context, minutes: Int): List<Unlocks.Unlock> { val p = prefs(context); return runCatching { TrophyData.recent(ask(p.getString("user", null)!!, p.getString("key", null)!!, "API_GetUserRecentAchievements", "&m=$minutes")) }.getOrDefault(emptyList()) }

    /** Never on the main thread. Points and rank, or null signed out or offline. */
    fun score(context: Context): Pair<Int, Int>? { val p = prefs(context); return runCatching { TrophyData.score(ask(p.getString("user", null)!!, p.getString("key", null)!!, "API_GetUserSummary", "&g=0&a=0")) }.getOrNull() }

    /** Never on the main thread. Null when the site has none for this game. */
    fun of(context: Context, game: Game): TrophyCase? {
        val p = prefs(context); val user = p.getString("user", null); val key = p.getString("key", null)
        if (user == null || key == null) throw Sorry("Sign in to RetroAchievements first: Start, Settings.")
        val system = Names.achievements[game.system.id] ?: return null
        val file = File(context.filesDir, "achievements-$system.json")
        if (!file.isFile || System.currentTimeMillis() - file.lastModified() > 7 * Store.DAY) {
            val list = ask(user, key, "API_GetGameList", "&i=$system&f=1")
            if (TrophyData.games(list).isNotEmpty()) { val next = File(context.filesDir, "achievements-new"); next.writeText(list); next.renameTo(file) }
        }
        val id = Names.pick(TrophyData.games(if (file.isFile) file.readText() else ""), game.title) { it.second }?.first ?: return null
        return TrophyData.game(ask(user, key, "API_GetGameInfoAndUserProgress", "&g=$id"))
    }

    /** An achievement's little picture. Never on the main thread. */
    fun badge(context: Context, t: Trophy): Bitmap? = runCatching {
        val name = t.badge.filter(Char::isLetterOrDigit) + if (t.earned) "" else "_lock"
        val file = File(File(context.cacheDir, "badges").apply { mkdirs() }, "$name.png")
        if (!file.isFile) file.writeBytes(Store.bytes("https://media.retroachievements.org/Badge/$name.png", 1 shl 20))
        BitmapFactory.decodeFile(file.path)
    }.getOrNull()
}

/** A game's achievements, kept fresh while they are on the screen. */
@SuppressLint("ViewConstructor")
class TrophyView(context: Context, private val told: (String) -> Unit = {}) : ScrollView(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val main = Handler(Looper.getMainLooper())
    private var worker = Executors.newFixedThreadPool(2)
    private var game: Game? = null
    private var turn = 0
    private var last = ""

    init { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(24)); isFocusable = false; addView(column) }

    fun show(to: Game?) {
        if (to?.id == game?.id) return
        game = to; turn++; last = ""; main.removeCallbacksAndMessages(null)
        column.removeAllViews()
        if (to != null) { say("Looking…"); load() }
    }

    private fun say(what: String) {
        column.removeAllViews(); last = ""
        column.addView(Glass.text(context, 16f, Glass.MUTED).apply { text = what; gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f); setPadding(dp(24), dp(60), dp(24), 0) }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun load() {
        val g = game ?: return; val mine = turn
        if (worker.isShutdown) worker = Executors.newFixedThreadPool(2)
        worker.execute {
            val r = runCatching { Trophies.of(context.applicationContext, g) }
            main.post {
                if (mine != turn) return@post
                r.onSuccess { if (it == null || it.all.isEmpty()) { say("No achievements for this game, or its name is too different to find."); told("") } else fill(it) }
                    // What is shown already stays: the internet comes and goes.
                    .onFailure { if (last.isEmpty()) say(it.message ?: "It didn't work.") }
                if (Trophies.player(context) != null && r.getOrNull()?.all?.isNotEmpty() != false) main.postDelayed({ if (mine == turn && isShown) load() }, 60_000)
            }
        }
    }

    private fun fill(c: TrophyCase) {
        told(c.words)
        val now = c.all.joinToString { "${it.id}${it.earned}" }
        if (now == last) return
        last = now
        val mine = turn; column.removeAllViews()
        column.addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = c.all.size; progress = c.earned; progressTintList = android.content.res.ColorStateList.valueOf(Glass.MINT) },
            LinearLayout.LayoutParams(-1, dp(8)).apply { setMargins(dp(4), dp(6), dp(4), dp(10)) })
        for (t in c.all) {
            val badge = ImageView(context)
            column.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(8), dp(4), dp(8)); alpha = if (t.earned) 1f else .78f
                addView(badge, LinearLayout.LayoutParams(dp(50), dp(50)).apply { rightMargin = dp(14) })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Glass.text(context, 16f, if (t.earned) Glass.MINT else Glass.INK, bold = true).apply { text = t.title })
                    addView(Glass.text(context, 13.5f, Glass.MUTED).apply { text = t.about; setPadding(0, dp(3), 0, 0); setLineSpacing(0f, 1.1f) })
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Glass.text(context, 14f, Glass.MUTED, bold = true).apply { text = (if (t.earned) "✓  " else "") + t.points; setPadding(dp(10), 0, dp(4), 0) })
            })
            worker.execute { if (mine == turn) Trophies.badge(context, t)?.let { b -> main.post { badge.setImageBitmap(b) } } }
        }
    }

    override fun onDetachedFromWindow() { turn++; game = null; main.removeCallbacksAndMessages(null); worker.shutdownNow(); super.onDetachedFromWindow() }
}

/** The same over the shelf, for a handheld with one screen. */
class TrophyWindow(private val activity: Activity, game: Game) : GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val line = Glass.text(activity, 14f, Glass.MUTED)
    private val list = TrophyView(activity) { line.text = it }
    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        window?.setBackgroundDrawable(ColorDrawable(Color.rgb(14, 16, 24)))
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(16), dp(22), dp(8))
            addView(Glass.text(activity, 21f, bold = true).apply { text = game.title }); addView(line.apply { setPadding(0, dp(6), 0, dp(8)) })
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }, ViewGroup.LayoutParams(-1, -1))
        list.show(game)
    }
    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        val far = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -110; KeyEvent.KEYCODE_DPAD_DOWN -> 110; KeyEvent.KEYCODE_BUTTON_L1 -> -400; KeyEvent.KEYCODE_BUTTON_R1 -> 400
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (!down) dismiss(); return true } else -> return false }
        if (down) list.smoothScrollBy(0, Glass.dp(activity, far))
        return true
    }
}
