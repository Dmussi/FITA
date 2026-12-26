package app.mussi.fita

import org.json.JSONArray
import org.json.JSONObject

class Trophy(val id: Int, val title: String, val about: String, val points: Int, val order: Int, val badge: String, val earned: Boolean, val hard: Boolean)

/** A game's achievements and which of them the player has. */
class TrophyCase(val id: Int, val title: String, all: List<Trophy>) {
    /** What is left comes first. */
    val all = all.sortedWith(compareBy({ it.earned }, { it.order }, { it.id }))
    val earned = all.count { it.earned }
    val points = all.filter { it.earned }.sumOf { it.points }
    val words = if (all.isEmpty()) "No achievements for this game yet" else "$earned of ${all.size} unlocked  ·  $points of ${all.sumOf { it.points }} points"
}

/** RetroAchievements' answers. */
object TrophyData {
    private fun JSONObject.words(name: String) = if (isNull(name)) "" else optString(name)

    fun game(body: String): TrophyCase? {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (o.optInt("ID") <= 0) return null
        // By number; a game with none has an empty list there instead.
        val all = o.optJSONObject("Achievements")
        return TrophyCase(o.getInt("ID"), o.words("Title"), all?.keys()?.asSequence()?.mapNotNull { all.optJSONObject(it) }?.map {
            val hard = it.words("DateEarnedHardcore").isNotBlank()
            Trophy(it.optInt("ID"), it.words("Title"), it.words("Description"), it.optInt("Points"), it.optInt("DisplayOrder"), it.words("BadgeName"), hard || it.words("DateEarned").isNotBlank(), hard)
        }?.toList().orEmpty())
    }

    /** A system's games that have achievements: number and title. */
    fun games(body: String): List<Pair<Int, String>> = runCatching { JSONArray(body).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } }.getOrDefault(emptyList())
        .filter { it.optInt("ID") > 0 && it.optInt("NumAchievements", 1) > 0 }.map { it.getInt("ID") to it.words("Title") }

    /** What was unlocked lately. The same one twice, once in each mode, is one. */
    fun recent(body: String): List<Unlocks.Unlock> = runCatching { JSONArray(body).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } }.getOrDefault(emptyList())
        .filter { it.optInt("AchievementID") > 0 }.map { Unlocks.Unlock(it.getInt("AchievementID"), it.words("Title"), it.optInt("Points")) }

    /** Points and place among all players; 0 when the site gives none. */
    fun score(body: String): Pair<Int, Int>? = player(body)?.let { it.second to JSONObject(body).optInt("Rank") }

    /** The player's name as the site writes it, and their points; null when it isn't an account. */
    fun player(body: String): Pair<String, Int>? = runCatching { JSONObject(body) }.getOrNull()?.let { o ->
        o.words("User").takeIf { it.isNotBlank() }?.let { it to maxOf(o.optInt("TotalPoints"), o.optInt("TotalSoftcorePoints")) }
    }
}
