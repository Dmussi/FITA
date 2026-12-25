package app.mussi.fita.core

import kotlin.random.Random

/**
 * When Cappy speaks, and with which of her lines. She doesn't talk over
 * herself, and doesn't say the same line twice running. Times in milliseconds.
 */
class Chatter(private val random: Random = Random.Default) {
    private val last = HashMap<String, Int>()
    private var until = Long.MIN_VALUE

    /** Which of [lines] to say for [what], or null: she is still speaking. */
    fun next(what: String, lines: Int, now: Long, takes: Long = 1500): Int? {
        if (lines <= 0 || now < until) return null
        val was = last[what]
        val pick = if (was == null || lines == 1) random.nextInt(lines) else (was + 1 + random.nextInt(lines - 1)) % lines
        last[what] = pick; until = now + takes
        return pick
    }

    /** True about one time in [n]. */
    fun rarely(n: Int) = random.nextInt(n) == 0
}
