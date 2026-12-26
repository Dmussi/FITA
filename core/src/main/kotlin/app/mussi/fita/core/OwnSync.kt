package app.mussi.fita.core

/** What FITA's own Syncthing needs told without Android: how folders are called, and how it is spoken to. */
object OwnSync {
    /** A path without the storage it is on: the same folder on a card and in the device is one. */
    fun inside(path: String): String = path.trimEnd('/').replace(Regex("^(/sdcard|/storage/(emulated/\\d+|self/primary|[^/]+))(/|$)"), "").trim('/')

    /** "RetroArch/saves": enough to know it by. */
    fun label(path: String): String = inside(path).split('/').takeLast(2).joinToString("/")

    /** What two devices show while they pair: the same on both, and on no others. */
    fun code(a: String, b: String): String = java.security.MessageDigest.getInstance("SHA-256").digest(listOf(a, b).sorted().joinToString("+").toByteArray()).take(8).map { "ABCDEFGHJKLMNPQRSTUVWXYZ2345679"[(it.toInt() and 255) % 31] }.joinToString("").chunked(4).joinToString(" ")

    /** Syncthing's settings file, made to stay on this network: no server hears of this device. */
    fun homely(config: String): String = listOf("globalAnnounceEnabled", "relaysEnabled", "natEnabled", "crashReportingEnabled").fold(config) { c, o -> c.replace("<$o>true</$o>", "<$o>false</$o>") }

    /** True for a folder that by its name holds saves. */
    fun saves(path: String): Boolean = Regex("save|state|memcard|memory ?card|sram|battery", RegexOption.IGNORE_CASE).containsMatchIn(inside(path))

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
