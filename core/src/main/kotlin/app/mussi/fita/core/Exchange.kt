package app.mussi.fita.core

/** What to do with a save that is here and somewhere else. */
object Exchange {
    enum class Do { NOTHING, SEND, FETCH, ASK }

    /**
     * By fingerprints: [here] and [there] now (null: no such save), and
     * [last], what both had when they were last the same. Only a side that
     * changed is carried over. When both did, or nothing is known of the
     * past, the player is asked. Nothing is ever deleted.
     */
    fun decide(here: String?, there: String?, last: String?): Do = when {
        here == there -> Do.NOTHING
        there == null -> Do.SEND
        here == null || here == last -> Do.FETCH
        there == last -> Do.SEND
        else -> Do.ASK
    }

    private val state = Regex("""\.state(\d*|\.auto)$""", RegexOption.IGNORE_CASE)
    fun state(name: String) = state.containsMatchIn(name)
    /** Battery saves travel. Save states only load in the same emulator, often the same version: only for who asks. */
    fun travels(name: String, states: Boolean = false) = SaveNames.conflict(name) == null && (states || !state(name))
}
