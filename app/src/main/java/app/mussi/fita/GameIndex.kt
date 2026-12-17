package app.mussi.fita

import java.text.Normalizer

fun homeOrder(ids:List<String>,recent:List<String>):List<Int> {
    val positions=ids.indices.associateBy { ids[it] }
    val known=recent.mapNotNull(positions::get).distinct()
    return if(known.isEmpty()) ids.indices.take(5) else known
}

private val marks = Regex("""\p{M}+""")
private val spaces = Regex("""[^\p{L}\p{N}]+""")
private fun fold(text:String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(marks,"").lowercase().replace(spaces," ").trim()

enum class CollectionTab(val caption:String) {
    ALL("All"), FAVORITES("Favorites"), RECENT("Recent")
}

data class IndexedGame(val id:String, val system:String, val filename:String) {
    val search = fold("$filename $system " + systems[system]?.name.orEmpty())
}

// All results are offsets in the original shelf. Identical titles can have different
// regions, discs or platforms, so display names are never used as identities.
class GameIndex(private val games:List<IndexedGame>) {
    private val byId = games.indices.associateBy { games[it].id }
    val starts = games.indices.filter { it==0 || games[it-1].system!=games[it].system }
    val platforms = starts.map { games[it].system }.distinct()
    fun systemStep(position:Int,direction:Int):Int {
        if(starts.size<2) return position
        val current=starts.binarySearch(position).let { if(it>=0) it else -it-2 }
        return starts[Math.floorMod(current+direction,starts.size)]
    }
    fun range(position:Int):IntRange {
        if(position !in games.indices) return IntRange.EMPTY
        val current=starts.binarySearch(position).let { if(it>=0) it else -it-2 }
        return starts[current] until (starts.getOrNull(current+1) ?: games.size)
    }
    fun results(query:String, system:String?, tab:CollectionTab, favorites:Set<String>, recent:List<String>):List<Int> {
        val terms=fold(query).split(' ').filter { it.isNotEmpty() }
        val source=if(tab==CollectionTab.RECENT) recent.distinct().mapNotNull(byId::get).asSequence()
            else games.indices.asSequence()
        return source.filter { i ->
            val game=games[i]
            (system==null || game.system==system) &&
                (tab!=CollectionTab.FAVORITES || game.id in favorites) &&
                terms.all { game.search.contains(it) }
        }.toList()
    }
}

fun rememberLaunch(recent:List<String>, id:String):List<String> =
    (listOf(id)+recent).distinct().take(30)
