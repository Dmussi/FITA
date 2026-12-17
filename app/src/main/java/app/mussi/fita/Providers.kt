package app.mussi.fita

import android.net.Uri
import org.json.JSONObject
import org.json.JSONArray
import java.net.URL
import java.net.HttpURLConnection
import java.text.Normalizer

const val SS="ScreenScraper"
const val DB="TheGamesDB"
const val LR="Libretro"
val screenIds=mapOf("atari2600" to 26,"gb" to 9,"gbc" to 10,"gba" to 12,"nes" to 3,"snes" to 4,
    "nds" to 15,"3ds" to 17,"n64" to 14,"gc" to 13,"switch" to 225,"psx" to 57,"psp" to 61,
    "megadrive" to 1,"genesis" to 1,"mastersystem" to 2,"gamegear" to 21,"pcengine" to 31)

val aliases=mapOf("atari2600" to "atari-2600","gb" to "nintendo-game-boy","gbc" to "nintendo-game-boy-color",
    "gba" to "nintendo-game-boy-advance","nes" to "nintendo-entertainment-system-nes",
    "snes" to "super-nintendo-snes","nds" to "nintendo-ds","3ds" to "nintendo-3ds",
    "n64" to "nintendo-64","gc" to "nintendo-gamecube","switch" to "nintendo-switch",
    "psx" to "sony-playstation","psp" to "sony-psp","megadrive" to "sega-genesis",
    "genesis" to "sega-genesis","mastersystem" to "sega-master-system","gamegear" to "sega-game-gear",
    "pcengine" to "turboGrafx-16")
fun matchKey(s:String)=Normalizer.normalize(s.lowercase().replace(Regex(", (the|a|an)$"),"")
    .replace(Regex("^(the|a|an) "),"").replace("&","and"),Normalizer.Form.NFD).filter { it.isLetterOrDigit() }
fun searchTitle(file:String)=displayTitle(file).replace(Regex("""\s*(\[[^]]*]|\((Rev |Disc |v)[^)]*\))""",RegexOption.IGNORE_CASE),"").trim()
fun platformMatch(system:String,name:String):Boolean {
    val key=matchKey(name)
    return key==matchKey(aliases.getValue(system)) || key==matchKey(systems.getValue(system).name) ||
        key in when(system) {
            "nes" -> listOf("nintendoentertainmentsystem","nes")
            "snes" -> listOf("supernintendoentertainmentsystem","snes")
            "psp" -> listOf("sonyplaystationportable","sonyplaystationportablepsp","psp")
            "psx" -> listOf("sonyplaystation1")
            "pcengine" -> listOf("necturbografx16","necpcengine","turbografx16pcengine")
            "gamegear" -> listOf("segagamegear")
            else -> emptyList()
        }
}
class ProviderError(val reason:String):Exception()
private fun JSONArray?.rows()=if(this==null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
private fun request(endpoint:String,args:Map<String,String>):JSONObject {
    val uri=Uri.parse(endpoint).buildUpon()
    args.forEach { (k,v)-> uri.appendQueryParameter(k,v) }
    val c=URL(uri.toString()).openConnection() as HttpURLConnection
    try {
        c.instanceFollowRedirects=false
        c.connectTimeout=10000
        c.readTimeout=18000
        c.setRequestProperty("User-Agent","FITA/0.8.7")
        when(c.responseCode) {
            200 -> Unit
            404 -> return JSONObject()
            401,403 -> throw ProviderError("Check your provider credentials and allowance.")
            429,430,431 -> throw ProviderError("Provider limit reached. Try again later.")
            else -> throw ProviderError("Provider returned HTTP "+c.responseCode)
        }
        val text=c.inputStream.bufferedReader().use { reader ->
            val out=StringBuilder()
            val buf=CharArray(8192)
            while(true) {
                val n=reader.read(buf)
                if(n<0) break
                check(out.length+n<=6000000)
                out.append(buf,0,n)
            }
            out.toString()
        }
        val json=runCatching { JSONObject(text) }.getOrElse { throw ProviderError("Invalid response. Check credentials and quota.") }
        if(json.optInt("code",200)!=200 || json.has("erreur") || json.optJSONObject("response")?.has("erreur")==true)
            throw ProviderError("Search failed. Check credentials and quota.")
        return json
    } finally { c.disconnect() }
}

class Provider(val name:String,private val keys:List<String>) {
    var remaining:Int?=null
        private set
    private fun dbRequest(path:String,params:Map<String,String> = emptyMap()):JSONObject {
        if(remaining==0) throw ProviderError("TheGamesDB allowance reached")
        val answer=request("https://api.thegamesdb.net/"+path,params+("apikey" to keys.first()))
        val left=answer.optInt("remaining_monthly_allowance",-1)
        if(left>=0) remaining=left+answer.optInt("extra_allowance",0)
        return answer
    }
    fun checkAllowance() { if(name==DB) dbRequest("v1/API/Limit") }
    private var platforms:JSONObject?=null
    fun links(g:Entry,title:String,coversOnly:Boolean=false):Map<String,String> {
        if(name==LR || title.isBlank()) return emptyMap()
        Thread.sleep(500)
        return if(name==SS) screen(g,title) else gamesDb(g,title,coversOnly || g.shot!=null)
    }
    private fun screen(g:Entry,title:String):Map<String,String> {
        val base="https://api.screenscraper.fr/api2/"
        val auth=mutableMapOf("devid" to keys[0],"devpassword" to keys[1],"softname" to keys[2],"output" to "json")
        if(keys[3].isNotBlank()) auth.putAll(mapOf("ssid" to keys[3],"sspassword" to keys[4]))
        val sys=screenIds.getValue(g.system)
        val games=request(base+"jeuRecherche.php",auth+mapOf("systemeid" to sys.toString(),"recherche" to title))
            .optJSONObject("response")?.optJSONArray("jeux").rows()
        val game=games.firstOrNull { row ->
            (row.optJSONObject("systeme")?.optInt("id",sys) ?: sys)==sys &&
                row.optJSONArray("noms").rows().any { matchKey(it.optString("text"))==matchKey(title) }
        } ?: return emptyMap()
        val media=game.optJSONArray("medias").rows().ifEmpty {
            request(base+"jeuInfos.php",auth+("gameid" to game.optString("id")))
                .optJSONObject("response")?.optJSONObject("jeu")?.optJSONArray("medias").rows()
        }
        val result=mutableMapOf<String,String>()
        val regions=listOf("us","wor","eu","br","jp")
        for(item in media.sortedBy { (regions.indexOf(it.optString("region"))+1).let { n -> if(n==0) 10 else n } }) {
            val type=when(item.optString("type")) {
                "box-2D" -> "Boxarts"
                "ss" -> "Snaps"
                "support-2D" -> "Media"
                else -> continue
            }
            val url=item.optString("url")
            val host=Uri.parse(url).host.orEmpty()
            if(url.startsWith("https://") && (host=="screenscraper.fr" || host.endsWith(".screenscraper.fr")))
                result.putIfAbsent(type,url)
        }
        return result
    }
    private fun platformId(g:Entry):Int {
        if(g.system=="switch") return 4971
        val list=platforms ?: dbRequest("v1/Platforms").getJSONObject("data").getJSONObject("platforms").also { platforms=it }
        return list.keys().asSequence().map { list.getJSONObject(it) }.firstOrNull {
            platformMatch(g.system,it.optString("name")) || platformMatch(g.system,it.optString("alias"))
        }?.getInt("id") ?: throw ProviderError("No TheGamesDB platform match for "+systems.getValue(g.system).name)
    }
    private fun gamesDb(g:Entry,title:String,coversOnly:Boolean):Map<String,String> {
        val platform=platformId(g)
        val response=dbRequest("v1.1/Games/ByGameName",mapOf("name" to title,"filter[platform]" to platform.toString(),
            "fields" to "platform","include" to "boxart"))
        val games=response.optJSONObject("data")?.optJSONArray("games").rows()
        val id=games.firstOrNull { it.optInt("platform")==platform && matchKey(it.optString("game_title"))==matchKey(title) }
            ?.optString("id") ?: return emptyMap()
        val covers=response.optJSONObject("include")?.optJSONObject("boxart")?.optJSONObject("data")?.optJSONArray(id).rows()
        val images=if(coversOnly || remaining==0) covers else covers+dbRequest("v1/Games/Images",mapOf("games_id" to id))
            .optJSONObject("data")?.optJSONObject("images")?.optJSONArray(id).rows()
        val result=mutableMapOf<String,String>()
        for(image in images) {
            val type=when(image.optString("type")) {
                "boxart" -> if(image.optString("side")=="front") "Boxarts" else continue
                "screenshot" -> "Snaps"
                else -> continue
            }
            val file=image.optString("filename")
            if(file.matches(Regex("""[\w./-]+""")) && !file.contains(".."))
                result.putIfAbsent(type,"https://cdn.thegamesdb.net/images/large/"+file)
        }
        return result
    }
}
