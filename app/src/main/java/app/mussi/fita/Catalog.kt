package app.mussi.fita

fun isUpgrade(installed:String,tag:String):Boolean {
    val pattern=Regex("""[0-9]{1,8}\.[0-9]{1,8}\.[0-9]{1,8}""")
    if(!tag.startsWith("v") || !pattern.matches(tag.drop(1)) || !pattern.matches(installed)) return false
    val before=installed.split('.').map(String::toInt)
    val after=tag.drop(1).split('.').map(String::toInt)
    for(i in 0..2) if(after[i]!=before[i]) return after[i]>before[i]
    return false
}

private val regionTag = Regex("""\s*\((?:USA|Europe|Japan|Brazil|World|Australia|Canada|UK|France|Germany|Spain|Italy|Korea|Asia|China)(?:, [A-Za-z ]+)*\)""", RegexOption.IGNORE_CASE)
fun displayTitle(file:String):String {
    val original = file.substringBeforeLast('.')
    return original.replace(regionTag,"").trim().ifBlank { original }
}
fun boxRatio(system:String, aspect:Float?):Float {
    val fallback = when(system) {
        "nes" -> .72f
        "psp" -> .58f
        "gc" -> .71f
        "switch" -> .62f
        "snes","n64" -> 1.38f
        else -> 1f
    }
    return aspect?.takeIf { it in .5f..1.65f } ?: fallback
}

data class Platform(val name:String, val core:String, val extensions:Set<String>)
fun systemFolder(name:String)=when(val id=name.trim().lowercase()) {
    "gamecube","ngc","nintendo gamecube","nintendo game cube","game cube" -> "gc"
    "nintendo switch","nintendo-switch","nsw","peanuts","peanuts native","peanutsnative","nx","ns","banananative" -> "switch"
    else -> id
}
val systems = mapOf(
    "gc" to Platform("GameCube","",setOf("iso","gcm","rvz","gcz","ciso","wia","tgc","m3u")),
    "switch" to Platform("Nintendo Switch","",setOf("nsp","xci","nro","nsz","xcz","nup")),
    "megadrive" to Platform("Mega Drive","genesis_plus_gx",setOf("md","gen","bin","smd","zip")),
    "genesis" to Platform("Genesis","genesis_plus_gx",setOf("md","gen","bin","smd","zip")),
    "mastersystem" to Platform("Master System","genesis_plus_gx",setOf("sms","zip")),
    "gamegear" to Platform("Game Gear","genesis_plus_gx",setOf("gg","zip")),
    "atari2600" to Platform("Atari 2600","stella",setOf("a26","bin","zip")),
    "pcengine" to Platform("PC Engine","mednafen_pce_fast",setOf("pce","zip")),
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
fun isNativeSwitch(system:String,file:String)=system=="switch" && file.endsWith(".nup",true)
fun switchSubfolder(name:String)=!name.startsWith(".") && !name.endsWith("-work",true) &&
    name.lowercase() !in setOf("pack","updates","dlc","firmware","keys","saves","cache")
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
