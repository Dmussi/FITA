package app.mussi.fita

import android.content.Context
import app.mussi.fita.core.Titles
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A guide kept for a game. [kind] is "plain" (text) or "web" (a page's body). */
class Guide(val id: String, val title: String, val from: String, val kind: String, val place: Float, val read: Long) {
    fun at(place: Float = this.place, read: Long = this.read) = Guide(id, title, from, kind, place, read)
}

/** One game's guides, in a folder of their own. The last one read is first. */
class GuideShelf(context: Context, game: Game) {
    // By name, not by file: the same game in another region keeps its guide.
    private val dir = File(context.filesDir, "guides/${game.system.id}-${Titles.fold(game.title).filter(Char::isLetterOrDigit).ifEmpty { game.id.hashCode().toString() }}")
    private val list = File(dir, "guides.json")

    fun all(): List<Guide> = runCatching {
        val a = JSONArray(list.readText())
        List(a.length()) { a.getJSONObject(it) }.map {
            Guide(it.getString("id"), it.getString("title"), it.optString("from"), it.getString("kind"), it.optDouble("place", 0.0).toFloat(), it.optLong("read"))
        }.sortedByDescending { it.read }
    }.getOrDefault(emptyList())

    private fun keep(all: List<Guide>) {
        dir.mkdirs()
        val a = JSONArray()
        for (g in all) a.put(JSONObject().put("id", g.id).put("title", g.title).put("from", g.from).put("kind", g.kind).put("place", g.place.toDouble()).put("read", g.read))
        val next = File(dir, "guides.new")
        next.writeText(a.toString())
        check(next.renameTo(list)) { "The list of guides can't be saved" }
    }

    private fun file(id: String) = File(dir, "$id.txt")
    fun text(guide: Guide): String = file(guide.id).readText()

    /** The same address saved again takes the old copy's place. */
    fun add(title: String, from: String, kind: String, text: String): Guide = synchronized(LOCK) {
        val now = System.currentTimeMillis()
        val old = all().filter { it.from == from }
        val g = Guide(now.toString(36), title.ifBlank { from }, from, kind, 0f, now)
        dir.mkdirs(); file(g.id).writeText(text)
        keep(all().filter { it.from != from } + g)
        old.forEach { file(it.id).delete() }
        g
    }

    fun remove(guide: Guide): Unit = synchronized(LOCK) { keep(all().filter { it.id != guide.id }); file(guide.id).delete() }
    fun mark(guide: Guide, place: Float) = synchronized(LOCK) { keep(all().map { if (it.id == guide.id) it.at(place.coerceIn(0f, 1f), System.currentTimeMillis()) else it }) }
    fun any() = list.length() > 2

    // Two screens can have the same game's guides open for a moment.
    private companion object { val LOCK = Any() }
}
