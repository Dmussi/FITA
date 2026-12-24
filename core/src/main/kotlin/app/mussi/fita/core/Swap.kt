package app.mussi.fita.core

import kotlin.math.*

/**
 * The consoles and the games take turns on the one shelf. Whichever leaves is
 * gone before the other comes, so they are never seen through each other.
 */
class Swap {
    /** How much each is there: 0 gone, 1 here. */
    var consoles = 1f; private set
    var games = 0f; private set
    /** Whose turn it is. */
    var toGames = false
    val resting get() = if (toGames) games == 1f && consoles == 0f else consoles == 1f && games == 0f

    /** Other games take the place of these. */
    fun again() { games = 0f }

    /** [ready] is false while the games have no covers yet. */
    fun step(seconds: Float, ready: Boolean) {
        val dt = seconds.coerceIn(0f, .05f)
        if (toGames) {
            consoles = max(0f, consoles - dt / LEAVES)
            if (consoles == 0f && ready) games = min(1f, games + dt / COMES)
        } else {
            games = max(0f, games - dt / LEAVES)
            if (games == 0f) consoles = min(1f, consoles + dt / COMES)
        }
    }

    companion object {
        const val LEAVES = .15f; const val COMES = .26f
        /** A small step aside as it fades, in the shelf's own measure of away. */
        fun aside(here: Float) = .11f * (1 - here) * (1 - here)
    }
}
