package app.mussi.fita

enum class LayoutMode(val caption:String) {
    CLASSIC("Single shelf"), SHELVES("Multiple shelves"), GRID("Grid"), CARTS("Cartridges")
}

fun columns(width:Float,size:Int)=(width/listOf(139f,183f,235f)[size]).toInt().coerceIn(2,10)
fun letter(title:String)=title.trim().firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'
fun timing(ms:Long):String {
    val minutes=ms.coerceAtLeast(0)/60000
    return when {
        ms in 1..59999 -> "<1 min"
        minutes<60 -> "$minutes min"
        else -> "${minutes/60}h ${minutes%60}m"
    }
}
fun facts(fields:Map<String,String>):String {
    val year=fields["releasedate"]?.take(4)?.takeIf { it.toIntOrNull() in 1900..2199 }
    val score=fields["rating"]?.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }
        ?.let { "${Math.round(it*100)}%" }
    return listOfNotNull(fields["developer"],fields["genre"],year,score).filter { it.isNotBlank() }.joinToString("  ·  ")
}
fun cores(id:String):List<String> {
    val main=systems.getValue(id).core
    val extra=when(id) {
        "gb","gbc" -> listOf("sameboy","mgba")
        "gba" -> listOf("vba_next","gpsp")
        "nes" -> listOf("nestopia","quicknes")
        "snes" -> listOf("snes9x2010","bsnes")
        "psx" -> listOf("swanstation","mednafen_psx_hw")
        "n64" -> listOf("parallel_n64")
        "megadrive","genesis","mastersystem","gamegear" -> listOf("picodrive")
        "pcengine" -> listOf("mednafen_supergrafx")
        "atari2600" -> listOf("stella2014")
        "nds" -> listOf("melonds","desmume")
        "psp" -> listOf("ppsspp")
        else -> emptyList()
    }
    return (listOf(main)+extra).filter { it.isNotEmpty() }
}
