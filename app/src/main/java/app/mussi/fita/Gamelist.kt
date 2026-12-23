package app.mussi.fita

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

/** ES-DE's and EmulationStation's gamelist.xml: what each game is about. */
object Gamelist {
    class Entry(val about: String, val facts: String)

    private val wanted = setOf("path", "desc", "developer", "genre", "releasedate", "players")

    /** By file name, in lower case. A broken file gives what came before the break. */
    fun read(from: InputStream): Map<String, Entry> {
        val all = HashMap<String, Entry>()
        val x = Xml.newPullParser().apply { setInput(from, null) }
        val now = HashMap<String, String>()
        runCatching {
            var depth = 0
            while (true) when (x.next()) {
                XmlPullParser.START_TAG -> {
                    depth++
                    if (x.name == "game") now.clear()
                    else if (x.name in wanted && depth <= 3) { val tag = x.name; now[tag] = x.nextText().trim(); depth-- }
                }
                XmlPullParser.END_TAG -> {
                    depth--
                    val file = now["path"]?.substringAfterLast('/')?.lowercase()
                    if (x.name == "game" && !file.isNullOrEmpty()) all[file] = Entry(now["desc"].orEmpty().take(4000),
                        listOfNotNull(now["releasedate"]?.take(4)?.takeIf { y -> y.all(Char::isDigit) && y.length == 4 && y > "1950" }, now["developer"], now["genre"],
                            now["players"]?.let { if (it == "1") "1 player" else "$it players" }).filter { it.isNotBlank() }.joinToString("  ·  "))
                }
                XmlPullParser.END_DOCUMENT -> return@runCatching
            }
        }
        return all
    }
}
