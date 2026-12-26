package app.mussi.fita

import android.content.Context
import android.os.SystemClock
import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.Played
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** What stands on the first shelf: a console, or some games kept together. */
class Place(val id: String, val name: String, val games: List<Game>, val system: GameSystem? = null) {
    /** Its picture changes with the games it shows. */
    val look get() = if (system != null) id else id + games.take(3).joinToString { it.key }.hashCode()
    val count get() = "${games.size} ${if (games.size == 1) "game" else "games"}"
}

/** Favorites and the player's own collections, by [Game.key]. */
class Collections(private val context: Context) {
    private val file = File(context.filesDir, "collections.json")
    private val all = LinkedHashMap<String, LinkedHashSet<String>>()

    init { runCatching {
        val a = JSONArray(file.readText())
        for (i in 0 until a.length()) a.getJSONObject(i).let { o -> all[o.getString("name")] = o.getJSONArray("games").let { g -> (0 until g.length()).mapTo(LinkedHashSet()) { g.getString(it) } } }
    } }

    private fun keep() {
        val a = JSONArray(); for ((n, g) in all) a.put(JSONObject().put("name", n).put("games", JSONArray(g.toList())))
        val next = File(context.filesDir, "collections.new"); next.writeText(a.toString()); next.renameTo(file)
    }

    val names get() = all.keys.filter { it != FAVORITES }
    fun has(name: String, game: Game) = all[name]?.contains(game.key) == true
    /** True when the game is in it now. */
    fun flip(name: String, game: Game): Boolean {
        val set = all.getOrPut(name) { LinkedHashSet() }
        val now = if (set.remove(game.key)) false else set.add(game.key)
        keep(); return now
    }
    fun make(name: String) { all.getOrPut(name.trim().take(40)) { LinkedHashSet() }; keep() }
    fun drop(name: String) { all.remove(name); keep() }

    /** Those with games in them, then the consoles. */
    fun places(library: List<Game>, plays: Plays): List<Place> {
        val by = library.associateBy { it.key }
        val kept = (listOf(FAVORITES) + names).mapNotNull { n ->
            val games = all[n].orEmpty().mapNotNull(by::get).sortedBy { app.mussi.fita.core.Titles.sortKey(it.title) }
            if (games.isEmpty()) null else Place(if (n == FAVORITES) "favorites" else "own:$n", n, games)
        }
        val recent = plays.recent().mapNotNull(by::get).take(24)
        return (if (recent.isEmpty()) emptyList() else listOf(Place("recent", "Recently Played", recent))) + kept +
            library.groupBy { it.system }.map { (s, g) -> Place(s.id, s.name, g, s) }
    }

    companion object { const val FAVORITES = "Favorites" }
}

/** Where the player is with a game. */
enum class Mark(val label: String) { PLAYING("Playing"), BACKLOG("Backlog"), BEATEN("Beaten"), COMPLETED("Completed"), DROPPED("Dropped") }

/** Each game's [Mark], by [Game.key]. Kept on this device only. */
class Marks(private val context: Context, private val plays: Plays) {
    private val file = File(context.filesDir, "marks.json")
    private val all = HashMap<String, Mark>()
    init { runCatching { val o = JSONObject(file.readText()); for (k in o.keys()) Mark.entries.firstOrNull { it.name == o.getString(k) }?.let { all[k] = it } } }

    /** What the player said, and else what it looks like: played for a while, and lately. */
    fun of(game: Game): Mark? = all[game.key] ?: plays.of(game)?.takeIf { it.seconds >= 1800 && System.currentTimeMillis() - it.last < 21L * 86_400_000 }?.let { Mark.PLAYING }
    fun set(game: Game, mark: Mark?) {
        if (mark == null) all.remove(game.key) else all[game.key] = mark
        val o = JSONObject(); for ((k, m) in all) o.put(k, m.name)
        val next = File(context.filesDir, "marks.new"); next.writeText(o.toString()); next.renameTo(file)
    }
}

/** How often and how long each game was played from FITA. Kept on this device only. */
class Plays(private val context: Context) {
    class Record(var times: Int = 0, var seconds: Long = 0, var last: Long = 0)

    private val file = File(context.filesDir, "plays.json")
    private val now = context.getSharedPreferences("playing", Context.MODE_PRIVATE)
    private val games = HashMap<String, Record>()
    private val days = HashMap<Long, Long>()

    init { runCatching {
        val o = JSONObject(file.readText())
        o.getJSONObject("games").let { g -> for (k in g.keys()) g.getJSONArray(k).let { games[k] = Record(it.getInt(0), it.getLong(1), it.getLong(2)) } }
        o.getJSONObject("days").let { d -> for (k in d.keys()) days[k.toLong()] = d.getLong(k) }
    } }

    private fun keep() {
        val g = JSONObject(); for ((k, r) in games) g.put(k, JSONArray().put(r.times).put(r.seconds).put(r.last))
        val d = JSONObject(); for ((k, s) in days) if (k > today() - 400) d.put(k.toString(), s)
        val next = File(context.filesDir, "plays.new"); next.writeText(JSONObject().put("games", g).put("days", d).toString()); next.renameTo(file)
    }

    private fun boot() = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    /** Written down at once: Android may close FITA while a big game runs. */
    fun start(game: Game) { now.edit().putString("game", game.key).putLong("awake", SystemClock.uptimeMillis()).putLong("boot", boot()).putLong("at", System.currentTimeMillis()).commit() }
    /** The game never came up. */
    fun forget() { now.edit().clear().apply() }

    /** Back in FITA. True when something was written down. */
    fun finish(): Boolean {
        val key = now.getString("game", null) ?: return false
        val seconds = Played.session(now.getLong("awake", 0), now.getLong("boot", 0), SystemClock.uptimeMillis(), boot())
        val at = now.getLong("at", 0)
        now.edit().clear().apply()
        // A look at the wrong game isn't playing it.
        if (seconds in 1..19) return false
        games.getOrPut(key) { Record() }.apply { times++; this.seconds += seconds; last = at }
        val day = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        days[day] = (days[day] ?: 0) + seconds
        keep(); return true
    }

    fun today() = LocalDate.now().toEpochDay()
    fun of(game: Game): Record? = games[game.key]
    fun recent(): List<String> = games.entries.sortedByDescending { it.value.last }.map { it.key }
    fun total() = games.values.sumOf { it.seconds }
    fun day(day: Long) = days[day] ?: 0
    fun streaks() = Played.streaks(days.filterValues { it >= 60 }.keys, today())

    /** "Played 3 h 20 min, yesterday", or nothing. */
    fun words(game: Game): String {
        val r = of(game) ?: return ""
        val t = Played.time(r.seconds); val day = java.time.Instant.ofEpochMilli(r.last).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        return listOf("Played" + if (t.isEmpty()) "" else " $t", Played.ago(day, today())).joinToString(if (t.isEmpty()) " " else ", ")
    }
}
