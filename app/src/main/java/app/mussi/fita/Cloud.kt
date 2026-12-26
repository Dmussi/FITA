package app.mussi.fita

/** Somewhere saves are kept for every device of the player's. */
interface Cloud {
    /** [id] is the place's own; [print] the fingerprint of what is in it, as [Cloud.print] makes it. */
    class Item(val id: String, val name: String, val print: String, val time: Long, val size: Long, val by: String)
    val name: String
    fun print(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    /** Whether this game's saves can be kept there at all. */
    fun knows(system: String, stem: String): Boolean = true
    /** The saves of one game, one of each name, the newest. */
    fun list(system: String, stem: String): List<Item>
    fun get(item: Item): ByteArray
    fun put(system: String, stem: String, file: String, bytes: ByteArray, over: Item?, by: String)
}
