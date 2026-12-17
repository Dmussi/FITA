package app.mussi.fita

import org.json.JSONArray
import org.json.JSONObject

/**
 * The player's own collections, ported from D-Slot (CollectionsData):
 * named groups of games, a game in as many as they like, kept by game id
 * in the shelf preferences. Library's Collections ▾ shows one; X on a game
 * puts it in or takes it out.
 */
data class Collections(val lists:List<Group> = emptyList()) {
    data class Group(val name:String, val games:List<String>)

    fun names():List<String> = lists.map { it.name }
    fun of(name:String):Group? = lists.firstOrNull { it.name.equals(name, ignoreCase = true) }
    fun holds(name:String, game:String):Boolean = of(name)?.games?.contains(game) == true

    /** A new empty collection; unchanged when the name is blank or taken. */
    fun create(name:String):Collections {
        val clean = clean(name)
        if(clean.isEmpty() || of(clean) != null) return this
        return copy(lists = lists + Group(clean, emptyList()))
    }

    fun toggle(name:String, game:String):Collections = copy(lists = lists.map {
        if(!it.name.equals(name, ignoreCase = true)) it
        else if(game in it.games) it.copy(games = it.games - game) else it.copy(games = it.games + game)
    })

    fun rename(from:String, to:String):Collections {
        val clean = clean(to)
        if(clean.isEmpty() || (of(clean) != null && !clean.equals(from, ignoreCase = true))) return this
        return copy(lists = lists.map { if(it.name.equals(from, ignoreCase = true)) it.copy(name = clean) else it })
    }

    fun delete(name:String):Collections = copy(lists = lists.filterNot { it.name.equals(name, ignoreCase = true) })

    fun encode():String = JSONObject().put("lists", JSONArray().apply {
        lists.forEach { put(JSONObject().put("name", it.name).put("games", JSONArray(it.games))) }
    }).toString()

    companion object {
        const val KEY = "collections"
        const val MAX_NAME = 24

        fun clean(name:String):String = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

        fun decode(text:String?):Collections = try {
            val array = JSONObject(text ?: "{}").optJSONArray("lists") ?: JSONArray()
            Collections((0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val games = o.optJSONArray("games") ?: JSONArray()
                Group(clean(o.optString("name")), (0 until games.length()).map { games.optString(it) }
                    .filter { it.isNotBlank() }.distinct()).takeIf { it.name.isNotEmpty() }
            }.distinctBy { it.name.lowercase() })
        } catch(_:Exception) { Collections() }
    }
}
