package app.mussi.fita

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.mussi.fita.core.Club
import org.json.JSONArray
import java.util.concurrent.Executors

/** Coins that wait for Cappy until she is visited, and the club's badges. */
object Rewards {
    private fun prefs(c: Context) = c.getSharedPreferences("rewards", Context.MODE_PRIVATE)

    @Synchronized fun owe(c: Context, coins: Int, trophy: Boolean) {
        val p = prefs(c); val k = if (trophy) "trophies" else "club"
        p.edit().putInt("$k coins", p.getInt("$k coins", 0) + coins).putInt("$k count", p.getInt("$k count", 0) + 1).apply()
    }
    class Waiting(val coins: Int, val news: List<String>)
    /** Everything that waits, once. */
    @Synchronized fun collect(c: Context): Waiting {
        val p = prefs(c); val a = p.getInt("trophies coins", 0); val n = p.getInt("trophies count", 0); val b = p.getInt("club coins", 0)
        if (a + b > 0) p.edit().remove("trophies coins").remove("trophies count").remove("club coins").remove("club count").apply()
        return Waiting(a + b, listOfNotNull(if (a > 0) "+$a for $n ${if (n == 1) "achievement" else "achievements"}" else null, if (b > 0) "+$b from the club" else null))
    }

    /** Each month's badge, the newest first: bronze for one of the club's games, silver for two, gold for more, and the paw for the quarter's long one. */
    fun badges(c: Context): Map<String, Int> {
        val p = prefs(c); val beaten = p.getStringSet("beaten", null).orEmpty().groupBy { it.substringBefore('|') }; val paws = p.getStringSet("paws", null).orEmpty()
        return beaten.toSortedMap(reverseOrder()).mapValues { (m, all) -> if (m in paws) R.drawable.badge_paw else when (all.size) { 1 -> R.drawable.badge_bronze; 2 -> R.drawable.badge_silver; else -> R.drawable.badge_gold } }
    }

    class Won(val coins: Int, val month: String, val badge: Int)
    /** [game] was just beaten. What that brings when it is one of this month's, once for each. */
    fun beaten(c: Context, game: Game): Won? {
        val m = Community.kept(c) ?: return null
        val pick = m.picks.firstOrNull { Club.mine(listOf(game), it.title, it.consoles, { g -> g.system.id }, { g -> g.title }) != null } ?: return null
        val p = prefs(c); val done = p.getStringSet("beaten", null).orEmpty(); val id = "${m.id}|${pick.title}"
        if (id in done) return null
        val coins = when (pick.kind) { "GotQ" -> 50; "GotW" -> 10; else -> 30 }
        p.edit().putStringSet("beaten", done + id).apply { if (pick.kind == "GotQ") putStringSet("paws", p.getStringSet("paws", null).orEmpty() + m.id) }.apply()
        owe(c, coins, false)
        return Won(coins, m.name, badges(c).getValue(m.id))
    }
}

/** What the player unlocks on RetroAchievements while a game is on. */
object Unlocks {
    class Unlock(val id: Int, val title: String, val points: Int) { val coins get() = (1 + points / 10).coerceIn(1, 5) }

    private const val EVERY = 45_000L
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var turn = 0
    private var here = 0; private var coins = 0
    private fun prefs(c: Context) = c.getSharedPreferences("rewards", Context.MODE_PRIVATE)

    /** A game started. While it's on, [told] hears of what is new, if there's a screen to say it on. */
    fun start(c: Context, game: Game, told: ((List<Unlock>) -> Unit)?) {
        turn++; here = 0; coins = 0; main.removeCallbacksAndMessages(null)
        val app = c.applicationContext
        if (Trophies.player(app) == null || !Trophies.has(game)) { prefs(app).edit().remove("since").apply(); return }
        prefs(app).edit().putLong("since", System.currentTimeMillis()).apply()
        if (told == null) return
        val mine = turn
        lateinit var again: Runnable
        again = Runnable { worker.execute { val new = look(app); main.post { if (mine == turn) { if (new.isNotEmpty()) told(new); main.postDelayed(again, EVERY) } } } }
        main.postDelayed(again, EVERY)
    }

    /** Back in FITA: a last look, and all there was to celebrate. How many, and their coins. */
    fun finish(c: Context, then: (Int, Int) -> Unit) {
        val app = c.applicationContext
        if (prefs(app).getLong("since", 0) == 0L) return
        turn++; main.removeCallbacksAndMessages(null)
        worker.execute { look(app); val n = here; val o = coins; prefs(app).edit().remove("since").apply(); main.post { if (n > 0) then(n, o) } }
    }

    /** Never on the main thread. What was unlocked since the game started and nobody told her yet. */
    private fun look(c: Context): List<Unlock> {
        val p = prefs(c); val since = p.getLong("since", 0); if (since == 0L) return emptyList()
        val minutes = ((System.currentTimeMillis() - since) / 60_000 + 2).coerceIn(2, 24 * 60)
        val known = runCatching { JSONArray(p.getString("known", "[]")).let { a -> (0 until a.length()).map { a.getInt(it) } } }.getOrDefault(emptyList())
        val new = Trophies.recent(c, minutes.toInt()).filter { it.id !in known }.distinctBy { it.id }
        if (new.isEmpty()) return new
        p.edit().putString("known", JSONArray((known + new.map { it.id }).takeLast(400)).toString()).apply()
        for (u in new) { Rewards.owe(c, u.coins, true); here++; coins += u.coins }
        return new
    }
}
