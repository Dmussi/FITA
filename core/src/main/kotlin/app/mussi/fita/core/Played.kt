package app.mussi.fita.core

/** Play time in words. */
object Played {
    /** "45 min", "3 h 20 min", "12 h". Under a minute there is nothing to say. */
    fun time(seconds: Long): String {
        val m = seconds / 60
        return when { m < 1 -> ""; m < 60 -> "$m min"; m >= 600 || m % 60 == 0L -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" }
    }

    /** Days are counted from 1970, in the player's own time zone. */
    fun ago(day: Long, today: Long): String = when (val d = today - day) {
        in Long.MIN_VALUE..0 -> "today"; 1L -> "yesterday"; in 2..13 -> "$d days ago"; in 14..59 -> "${d / 7} weeks ago"; in 60..729 -> "${d / 30} months ago"; else -> "${d / 365} years ago"
    }

    /** Days in a row with some play in them: up to today, or yesterday while today is still young, and the most there ever were. */
    fun streaks(days: Set<Long>, today: Long): Pair<Int, Int> {
        fun back(from: Long): Int { var n = 0; while (from - n in days) n++; return n }
        return maxOf(back(today), back(today - 1)) to (days.filter { it + 1 !in days }.maxOfOrNull(::back) ?: 0)
    }

    /**
     * How long a game was really played. [awake] clocks stop while the device
     * sleeps, so a night with the lid shut doesn't count. After a restart of
     * the device the start says nothing: 0.
     */
    fun session(awakeThen: Long, bootThen: Long, awakeNow: Long, bootNow: Long): Long =
        if (kotlin.math.abs(bootThen - bootNow) > 120_000 || awakeNow < awakeThen) 0 else ((awakeNow - awakeThen) / 1000).coerceAtMost(12 * 3600)

    /** The titles that fit what was typed: those that start with it first, then a word that does, then the rest. */
    fun <T> find(typed: String, all: List<T>, title: (T) -> String): List<T> {
        val want = Titles.fold(typed); if (want.isEmpty()) return emptyList()
        return all.mapNotNull { g ->
            val t = Titles.fold(title(g))
            val rank = if (t.startsWith(want) || Titles.sortKey(title(g)).startsWith(want)) 0 else if (" $want" in t) 1 else if (want in t) 2 else return@mapNotNull null
            Triple(rank, t, g)
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    }
}
