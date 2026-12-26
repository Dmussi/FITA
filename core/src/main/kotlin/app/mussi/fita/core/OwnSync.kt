package app.mussi.fita.core

/** What FITA's own Syncthing needs told without Android: how folders are called, and how it is spoken to. */
object OwnSync {
    /** A path without the storage it is on: the same folder on a card and in the device is one. */
    fun inside(path: String): String = path.trimEnd('/').replace(Regex("^(/sdcard|/storage/(emulated/\\d+|self/primary|[^/]+))(/|$)"), "").trim('/')

    /** "RetroArch/saves": enough to know it by. */
    fun label(path: String): String = inside(path).split('/').takeLast(2).joinToString("/")

    /** The number devices share a folder by. The same folder gets the same one everywhere, so two FITAs agree without being told. */
    fun id(path: String, taken: Set<String> = emptySet()): String {
        val own = Titles.fold(label(path)).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "folder" }
        return if (own !in taken) own else generateSequence(2) { it + 1 }.map { "$own-$it" }.first { it !in taken }
    }

    /** Why a folder can't be synced, or null. */
    fun refused(path: String): String? = when {
        inside(path).isEmpty() -> "That's the whole storage. Choose a folder inside it."
        inside(path).equals("Android", true) || Regex("^Android/(data|obb)(/|$)", RegexOption.IGNORE_CASE).containsMatchIn(inside(path)) -> "Android keeps that folder closed to other apps. Have your emulator save somewhere else, like RetroArch/saves."
        else -> null
    }

    /** One question. HTTP/1.0, so the answer comes whole and the line closes after it. */
    fun question(method: String, what: String, key: String, body: ByteArray?): ByteArray =
        ("$method $what HTTP/1.0\r\nHost: localhost\r\nX-API-Key: $key\r\n" + (if (body != null) "Content-Type: application/json\r\n" else "") + "Content-Length: ${body?.size ?: 0}\r\n\r\n").toByteArray() + (body ?: ByteArray(0))

    /** The answer's number and what it holds. Null when it was cut short. */
    fun answer(all: ByteArray): Pair<Int, ByteArray>? {
        var i = 0
        while (i + 3 < all.size && !(all[i] == 13.toByte() && all[i + 1] == 10.toByte() && all[i + 2] == 13.toByte() && all[i + 3] == 10.toByte())) i++
        if (i + 3 >= all.size) return null
        val head = String(all, 0, i, Charsets.ISO_8859_1).split("\r\n"); val body = all.copyOfRange(i + 4, all.size)
        val code = head[0].split(' ').getOrNull(1)?.toIntOrNull() ?: return null
        val long = head.firstOrNull { it.startsWith("content-length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull()
        return if (long != null && body.size < long) null else code to body
    }
}
