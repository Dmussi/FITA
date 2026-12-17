package app.mussi.shelf

data class Platform(val name:String, val core:String, val extensions:Set<String>)
val systems = mapOf(
    "gba" to Platform("Game Boy Advance","mgba",setOf("gba","zip","7z")),
    "gb" to Platform("Game Boy","gambatte",setOf("gb","zip","7z")),
    "gbc" to Platform("Game Boy Color","gambatte",setOf("gbc","zip","7z")),
    "snes" to Platform("Super Nintendo","snes9x",setOf("smc","sfc","zip","7z")),
    "nes" to Platform("Nintendo Entertainment System","fceumm",setOf("nes","zip","7z")),
    "n64" to Platform("Nintendo 64","mupen64plus_next",setOf("n64","z64","v64","zip")),
    "nds" to Platform("Nintendo DS","",setOf("nds")),
    "3ds" to Platform("Nintendo 3DS","",setOf("3ds","cci","cxi","app")),
    "psx" to Platform("PlayStation","pcsx_rearmed",setOf("cue","chd","pbp","m3u")),
    "psp" to Platform("PlayStation Portable","",setOf("iso","cso","pbp","chd"))
)
fun key(name:String) = name.substringBeforeLast('.').lowercase()
fun accepts(system:String, file:String) = !file.startsWith(".") &&
    file.substringAfterLast('.', "").lowercase() in systems[system]?.extensions.orEmpty()

fun storagePath(id:String):String? {
    val volume = id.substringBefore(':')
    val path = id.substringAfter(':',"")
    if (path.isBlank() || path.startsWith('/') || ".." in path.split('/')) return null
    return when {
        volume == "primary" -> "/storage/emulated/0/$path"
        volume.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) -> "/storage/$volume/$path"
        else -> null
    }
}
