package app.mussi.fita

import app.mussi.fita.core.Step
import app.mussi.fita.core.StoreApp
import org.json.JSONArray
import org.json.JSONObject

/** Reads lists in Obtainium's export format. */
object Pack {
    /** The Obtainium Emulation Pack, by RJNY and others: public domain. */
    const val REPO = "RJNY/Obtainium-Emulation-Pack"
    const val MINE = "My Apps"

    fun read(text: String): List<StoreApp> {
        val all = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("apps")
        // One entry FITA can't follow doesn't cost the others.
        return (0 until all.length()).mapNotNull { runCatching { app(all.getJSONObject(it)) }.getOrNull() }
    }

    private fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /** Some entries have a number where a package belongs. RetroArch's is known. */
    private fun packageOf(id: String, url: String) = if ('.' in id) id else if ("//buildbot.libretro.com/" in url) "com.retroarch.aarch64" else ""

    private fun app(o: JSONObject): StoreApp {
        // An export keeps the settings as text inside the text.
        val s = when (val x = o.opt("additionalSettings")) { is JSONObject -> x; is String -> JSONObject(x.ifBlank { "{}" }); else -> JSONObject() }
        val url = o.getString("url"); require(url.startsWith("https://"))
        val filters = listOf("apkFilterRegEx", "filterReleaseTitlesByRegEx", "versionExtractionRegEx", "customLinkFilterRegex")
        filters.forEach { Regex(s.optString(it)) }
        return StoreApp(
            id = packageOf(o.optString("id"), url), name = o.optString("name").ifBlank { s.optString("appName") }.ifBlank { url }.trim(), author = o.optString("author").trim(), url = url,
            source = o.optString("overrideSource").let { if (it == "null") "" else it },
            kinds = o.optJSONArray("categories").let { a -> if (a == null) emptyList() else (0 until a.length()).map(a::getString) },
            about = s.optString("about").trim(),
            apkFilter = s.optString("apkFilterRegEx"), apkFilterOut = s.optBoolean("invertAPKFilter"), apkIndex = o.optInt("preferredApkIndex"),
            previews = s.optBoolean("includePrereleases"), titleFilter = s.optString("filterReleaseTitlesByRegEx"),
            noDownload = s.optBoolean("trackOnly"), otherId = o.optBoolean("allowIdChange"),
            versionPattern = s.optString("versionExtractionRegEx"), versionGroups = s.optString("matchGroupToUse"), versionFromPage = s.optBoolean("versionExtractWholePage"),
            titleIsVersion = s.optBoolean("releaseTitleAsVersion"), dateIsVersion = s.optBoolean("releaseDateAsVersion"),
            linkFilter = s.optString("customLinkFilterRegex"), anyLink = s.optBoolean("matchLinksOutsideATags"),
            byName = s.optBoolean("sortByLastLinkSegment"), reverse = s.optBoolean("reverseSort"), asIs = s.optBoolean("skipSort"),
            steps = s.optJSONArray("intermediateLink").objects().map {
                Step(it.optString("customLinkFilterRegex"), it.optBoolean("filterByLinkText"), it.optBoolean("sortByLastLinkSegment"), it.optBoolean("reverseSort"), it.optBoolean("skipSort")) },
            headers = s.optJSONArray("requestHeader").objects().mapNotNull { h -> h.optString("requestHeader").split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } },
        )
    }

    /** An app added by its address: a project on GitHub or Codeberg, an
     *  F-Droid page, or any page with a download on it. */
    fun mine(typed: String): JSONObject? {
        val url = typed.trim().let { if ("://" in it) it else if (Regex("""[\w-]+/[\w.-]+""").matches(it)) "https://github.com/$it" else "https://$it" }.trimEnd('/')
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return null
        if (u.scheme != "https" || '.' !in host) return null
        val parts = u.path.orEmpty().split('/').filter(String::isNotEmpty)
        val o = JSONObject().put("id", "").put("name", host).put("author", "").put("url", url).put("categories", JSONArray().put(MINE)).put("overrideSource", "HTML")
        when (host) {
            "github.com", "codeberg.org" -> { if (parts.size < 2) return null
                o.put("url", "https://$host/${parts[0]}/${parts[1]}").put("name", parts[1]).put("author", parts[0]).put("overrideSource", if (host == "github.com") "GitHub" else "Codeberg") }
            "f-droid.org", "apt.izzysoft.de" -> parts.lastOrNull { '.' in it }.let { if (it == null) return null; o.put("id", it).put("name", it).put("overrideSource", "") }
        }
        return o
    }
}
