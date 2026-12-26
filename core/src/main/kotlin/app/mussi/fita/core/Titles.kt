package app.mussi.fita.core

import java.text.Normalizer

object Titles {
    private val tag = Regex("""\s*[(\[][^()\[\]]*[)\]]""")
    /** What a bracket that was never opened leaves at the end: "Orbitv65536]". */
    private val torn = Regex("""\s*(v\d+)?[)\]]+$""")
    private val article = Regex("""^(.+?), (The|A|An|Le|La|Les|El|Los|O|Os|As|Der|Die|Das)\b(.*)$""")
    private val marks = Regex("""\p{M}+""")

    /** A name without its (tags) and [tags], those inside others too. */
    fun bare(stem: String): String {
        var s = stem
        while (true) { val t = s.replace(tag, ""); if (t == s) break; s = t }
        return if (s.contains('(') || s.contains('[')) s else s.replace(torn, "")
    }

    /** "Legend of Orbit, The - Moon (USA) (Rev 1).gba" reads "The Legend of Orbit: Moon". */
    fun of(file: String): String {
        val stem = if ('.' in file.drop(1)) file.substringBeforeLast('.') else file
        val bare = bare(stem).replace('_', ' ').trim().ifBlank { stem }
        val turned = article.find(bare)?.let { "${it.groupValues[2]} ${it.groupValues[1]}${it.groupValues[3]}" } ?: bare
        return turned.replace(" - ", ": ")
    }

    /** What media files are matched by: the name without its extension. */
    fun key(file: String): String = file.substringBeforeLast('.').lowercase()

    /** Sorted as people file them: "The Orbit" under O, accents ignored. */
    fun sortKey(title: String): String = fold(title).removePrefix("the ").removePrefix("a ")

    fun letter(title: String): Char = sortKey(title).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase().trim()
}
