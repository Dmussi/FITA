package app.mussi.fita.core

/** Games kept in more than one ROM folder. Folders and files go by Android's
 *  document ids, like `primary:Roms/gba/Game.gba`. */
object Folders {
    /** The system a ROM folder is for, when it is one system's own. */
    fun own(root: String): GameSystem? = Systems.ofFolder(root.substringAfterLast('/').substringAfterLast(':'))

    /** Where a file lies inside its system's folder: copies of a game in two
     *  ROM folders share it, two discs that are both `disc.cue` don't. */
    fun spot(system: GameSystem, root: String, file: String): String {
        val inside = file.removePrefix(root).trimStart('/')
        return system.id + "/" + (if (own(root) != null) inside else inside.substringAfter('/')).lowercase()
    }

    /** All folders' games as one list. What an earlier folder has already is
     *  left out of a later one; within one folder everything stays. */
    fun <T> once(folders: List<List<T>>, spot: (T) -> String): List<T> {
        val seen = HashSet<String>()
        return folders.flatMap { games -> games.filter { spot(it) !in seen }.also { new -> new.mapTo(seen, spot) } }
    }
}
