package app.mussi.fita

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.mussi.fita.core.ScreenScraper
import app.mussi.fita.core.ScreenScraper.Media
import app.mussi.fita.core.Titles
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.zip.CRC32
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Covers, cartridges, spines and descriptions from ScreenScraper, with the
 * player's own account there. The player's own artwork always comes first;
 * these are kept in FITA's storage.
 */
object Scraper {
    /** Something to tell the player. [end]: no use in asking for the next game. */
    class Sorry(message: String, val end: Boolean = true, val busy: Boolean = false) : Exception(message)

    const val SITE = "https://www.screenscraper.fr"
    private const val API = "https://api.screenscraper.fr/api2/"

    // ---- The account -----------------------------------------------------------

    private fun prefs(c: Context) = c.getSharedPreferences("screenscraper", Context.MODE_PRIVATE)
    fun player(c: Context): String? = if (prefs(c).contains("pass")) prefs(c).getString("user", null) else null
    fun leave(c: Context) = prefs(c).edit().clear().apply()

    /** FITA's own key there, put in when it is built. */
    private fun own(c: Context, id: Int) = c.getString(id).let { s -> if (s.isEmpty()) "" else String(ByteArray(s.length / 2) { (s.substring(it * 2, it * 2 + 2).toInt(16) xor (it * 7 + 41 and 255)).toByte() }) }
    fun ready(c: Context) = own(c, R.string.scraper_id).isNotEmpty() && own(c, R.string.scraper_key).isNotEmpty()

    /** The password lies in the app's own space, and locked with a key that can't leave the device. */
    private fun lock(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("screenscraper", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("screenscraper", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun closed(text: String): String = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, lock()); Base64.encodeToString(iv + doFinal(text.toByteArray()), Base64.NO_WRAP) }
    private fun opened(text: String): String = Base64.decode(text, Base64.NO_WRAP).let { b ->
        Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, lock(), GCMParameterSpec(128, b, 0, 12)); String(doFinal(b, 12, b.size - 12)) }
    }

    /** Signs in, and gives back what the account may ask for in a day. Off the main thread. */
    fun enter(c: Context, user: String, pass: String): Int {
        val o = JSONObject(ask(c, "ssuserInfos.php", emptyList(), user to pass)).optJSONObject("response")?.optJSONObject("ssuser") ?: throw Sorry("ScreenScraper doesn't know this username and password.")
        prefs(c).edit().putString("user", user).putString("pass", closed(pass)).putInt("lines", lines(o)).apply()
        return o.optString("maxrequestsperday").toIntOrNull() ?: 0
    }

    /** How many things this account may ask at once: one for a new account, more for those who help the site. */
    fun lines(c: Context): Int = prefs(c).getInt("lines", 1).coerceIn(1, MOST)
    private fun lines(o: JSONObject) = o.optString("maxthreads").toIntOrNull() ?: 1
    /** It can have changed since the player signed in. */
    private fun relook(c: Context): Int {
        JSONObject(ask(c, "ssuserInfos.php", emptyList())).optJSONObject("response")?.optJSONObject("ssuser")?.let { prefs(c).edit().putInt("lines", lines(it)).apply() }
        return lines(c)
    }
    private const val MOST = 12

    // ---- Asking ------------------------------------------------------------------

    /** While many games are fetched: never more at once than the account may. */
    @Volatile private var gate: java.util.concurrent.Semaphore? = null
    private fun <T> open(address: String, read: (HttpURLConnection) -> T): T {
        val g = gate ?: return once(address, read)
        g.acquire()
        try {
            // The account can be in use elsewhere too: that is waited for, a little longer each time.
            for (wait in listOf(2000L, 5000L, 10_000L)) try { return once(address, read) } catch (e: Sorry) { if (!e.busy) throw e; Thread.sleep(wait) }
            return once(address, read)
        } finally { g.release() }
    }

    /** What is asked holds the password, so no address ever goes into a message or a log. */
    private fun <T> once(address: String, read: (HttpURLConnection) -> T): T {
        val at = URL(address); if (at.protocol != "https") throw Sorry("ScreenScraper's address isn't secure.")
        val c = at.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12_000; c.readTimeout = 40_000; c.setRequestProperty("User-Agent", "FITA")
            val code = c.responseCode
            if (code != 200) {
                val said = runCatching { String(c.errorStream.most(4096), Charsets.UTF_8) }.getOrDefault("")
                throw ScreenScraper.refusal(code, said)?.let { Sorry(it, busy = code == 429) } ?: Sorry("ScreenScraper doesn't know this game.", false)
            }
            return read(c)
        } finally { c.disconnect() }
    }

    private fun ask(c: Context, page: String, with: List<Pair<String, String>>, who: Pair<String, String>? = null): String {
        val p = prefs(c)
        val (user, pass) = who ?: ((p.getString("user", null) ?: throw Sorry("Sign in to ScreenScraper first.")) to (runCatching { opened(p.getString("pass", "")!!) }.getOrNull() ?: throw Sorry("Sign in to ScreenScraper again.")))
        val all = listOf("devid" to own(c, R.string.scraper_id), "devpassword" to own(c, R.string.scraper_key), "softname" to c.getString(R.string.scraper_name), "output" to "json", "ssid" to user, "sspassword" to pass) + with
        val said = open(API + page + all.joinToString("&", "?") { "${it.first}=${Uri.encode(it.second)}" }) { String(it.inputStream.most(6 shl 20), Charsets.UTF_8) }
        // It also refuses in plain words with nothing wrong in the code.
        if (!said.trimStart().startsWith("{")) throw ScreenScraper.refusal(200, said)?.let { Sorry(it) } ?: Sorry("ScreenScraper doesn't know this game.", false)
        return said
    }

    /** The checksum a cartridge's game goes by. Discs go by their names. */
    private fun sum(c: Context, g: Game): Pair<String, Long>? = runCatching {
        c.contentResolver.openInputStream(g.rom)?.use { raw ->
            val zip = if (g.file.endsWith(".zip", true)) ZipInputStream(raw).also { z -> while (true) { val e = z.nextEntry ?: return null; if (!e.isDirectory) break } } else null
            val from = zip ?: raw; val crc = CRC32(); val b = ByteArray(1 shl 16); var n = 0L
            while (true) { val k = from.read(b); if (k < 0) break; crc.update(b, 0, k); n += k; if (n > 72L shl 20) return null }
            "%08X".format(crc.value) to n
        }
    }.getOrNull()

    /** All it knows of a game: its pictures, its description, its facts. */
    class Found(val media: List<Media>, val about: String, val facts: String)

    /** By its file, or else by its very title: files go by many names. */
    fun look(c: Context, g: Game): Found = try { byFile(c, g) } catch (e: Sorry) { if (e.end) throw e else named(c, g).firstOrNull()?.found ?: throw e }

    private fun named(c: Context, g: Game) = search(c, g, ScreenScraper.asked(g.title), false).filter { it.same }

    private fun byFile(c: Context, g: Game): Found {
        val with = mutableListOf("systemeid" to "${ScreenScraper.systems.getValue(g.system.id)}", "romtype" to "rom", "romnom" to g.file)
        sum(c, g)?.let { with += "crc" to it.first; with += "romtaille" to "${it.second}" }
        return read(ask(c, "jeuInfos.php", with), g.file)
    }

    fun read(json: String, file: String): Found {
        return read(JSONObject(json).optJSONObject("response")?.optJSONObject("jeu") ?: throw Sorry("ScreenScraper doesn't know this game.", false), file)
    }

    private fun read(o: JSONObject, file: String): Found {
        fun list(name: String) = o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()
        fun word(name: String) = o.optJSONObject(name)?.optString("text").orEmpty()
        val regions = ScreenScraper.regions(file)
        val dates = list("dates").associate { it.optString("region") to it.optString("text") }
        val genre = list("genres").firstOrNull()?.optJSONArray("noms")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()
        return Found(list("medias").map { Media(it.optString("type"), it.optString("region"), it.optString("url")) },
            list("synopsis").let { s -> s.firstOrNull { it.optString("langue") == "en" } ?: s.firstOrNull() }?.optString("text").orEmpty().trim().take(4000),
            ScreenScraper.facts(regions.firstNotNullOfOrNull { dates[it] } ?: dates.values.firstOrNull().orEmpty(), word("developpeur").ifBlank { word("editeur") },
                (genre.firstOrNull { it.optString("langue") == "en" } ?: genre.firstOrNull())?.optString("text").orEmpty(), word("joueurs")))
    }

    /** A game found by its name. */
    class Hit(val id: String, val name: String, val system: String, val year: String, val fits: Int, val same: Boolean, val found: Found) { val manual get() = found.media.any { it.type == "manuel" } }

    /** Games whose name has these words, the nearest first: on this game's system, or on any when it has none. */
    fun search(c: Context, g: Game, asked: String, elsewhere: Boolean = true): List<Hit> {
        val hits = LinkedHashMap<String, Hit>(); val all = ScreenScraper.full(asked); val regions = ScreenScraper.regions(g.file)
        for (here in if (elsewhere) listOf(true, false) else listOf(true)) {
            for (t in ScreenScraper.tries(asked)) {
                val said = try { ask(c, "jeuRecherche.php", (if (here) listOf("systemeid" to "${ScreenScraper.systems.getValue(g.system.id)}") else emptyList()) + ("recherche" to t)) } catch (e: Sorry) { if (e.end) throw e else continue }
                val list = JSONObject(said).optJSONObject("response")?.optJSONArray("jeux") ?: continue
                for (o in (0 until list.length()).mapNotNull(list::optJSONObject)) {
                    // With nothing found it sends one empty game.
                    val id = o.optString("id").ifEmpty { null } ?: continue
                    val names = o.optJSONArray("noms")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty().associate { it.optString("region") to it.optString("text") }.filterValues { it.isNotBlank() }
                    val name = (regions + "ss").firstNotNullOfOrNull { names[it] } ?: names.values.firstOrNull() ?: continue
                    val fits = ScreenScraper.fits(names.values.toList(), asked)
                    if (fits == 0 || name.startsWith("ZZZ", true)) continue
                    val found = read(o, g.file)
                    hits.getOrPut(id) { Hit(id, name, o.optJSONObject("systeme")?.optString("text").orEmpty(), found.facts.take(4).takeIf { y -> y.length == 4 && y.all(Char::isDigit) }.orEmpty(), fits, ScreenScraper.same(names.values.toList(), asked), found) }
                }
                if (hits.values.any { it.fits == all }) break
            }
            if (hits.isNotEmpty()) break
        }
        return hits.values.sortedWith(compareBy({ -it.fits }, { it.name.length })).take(30)
    }

    /** What the player picked takes the place of all that was there. */
    fun pick(c: Context, g: Game, hit: Hit): Game {
        val found = if (hit.found.media.isNotEmpty()) hit.found else read(ask(c, "jeuInfos.php", listOf("gameid" to hit.id)), g.file)
        val art = pictures(c, g, found, true) { true }
        if (art.isEmpty()) throw Sorry("ScreenScraper has no artwork for ${hit.name}.", false)
        unknown(c).edit().remove(g.key).apply(); Covers.pickId(c, g, hit.id)
        if (found.about.isNotEmpty() || found.facts.isNotEmpty()) Covers.tell(c, g, found.about, found.facts)
        return Game(g.system, g.file, g.rom, g.path, g.art.filterNot { it.key == "manuals" && it.value.scheme == "file" } + art, g.about.ifEmpty { found.about }, g.facts.ifEmpty { found.facts }, g.size)
    }

    /** The game's manual, fetched and kept. [tell] hears the bytes so far. */
    fun manual(c: Context, g: Game, hit: Hit?, tell: (Long) -> Unit, stop: () -> Boolean): Uri? {
        val regions = ScreenScraper.regions(g.file)
        fun of(f: Found?) = f?.let { ScreenScraper.manual(it.media, regions) }
        val known = if (hit != null) hit.found else Covers.pickedId(c, g)?.let { read(ask(c, "jeuInfos.php", listOf("gameid" to it)), g.file) } ?: try { byFile(c, g) } catch (e: Sorry) { if (e.end) throw e else null }
        // Another release of the same game may have the booklet this one lacks.
        val m = of(known) ?: (if (hit == null) named(c, g).firstNotNullOfOrNull { of(it.found) } else null) ?: throw Sorry("ScreenScraper has no manual under the name ${g.title}.", false)
        val to = Covers.manual(c, g); val next = java.io.File(to.path + ".new")
        try {
            open(m.url) { from ->
                from.inputStream.use { i -> next.outputStream().use { o ->
                    val b = ByteArray(1 shl 16); var n = 0L
                    while (true) { if (stop()) return@open; val k = i.read(b); if (k < 0) break; o.write(b, 0, k); n += k; tell(n); if (n > 400L shl 20) throw Sorry("This manual is too big.", false) }
                } }
            }
            if (stop()) return null
            if (next.length() < 5 || next.inputStream().use { i -> ByteArray(4).also { i.read(it) } }.toString(Charsets.US_ASCII) != "%PDF") throw Sorry("ScreenScraper sent no manual that can be read.", false)
            return if (next.renameTo(to)) Uri.fromFile(to) else null
        } finally { next.delete() }
    }

    private fun pictures(c: Context, g: Game, found: Found, picked: Boolean, wanted: (String) -> Boolean): Map<String, Uri> {
        val regions = ScreenScraper.regions(g.file); val art = HashMap<String, Uri>()
        for (kind in ScreenScraper.kinds.keys) {
            if (!wanted(kind)) continue
            val m = ScreenScraper.pick(found.media, kind, regions) ?: continue
            val b = try { open(m.url + "&maxwidth=1000&maxheight=1000") { it.inputStream.most(14 shl 20) } } catch (e: Sorry) { if (e.end) throw e else continue }
            Covers.save(c, g, kind, b, picked)?.let { art[kind] = it }
        }
        return art
    }

    // ---- Getting -----------------------------------------------------------------

    /** Games with something missing that ScreenScraper may have. */
    fun missing(library: List<Game>) = library.filter { it.system.id in ScreenScraper.systems && listOf("covers", "backcovers", "spines", "physicalmedia", "titlescreens").any { k -> it.art[k] == null } }

    /** Those it didn't know, so they are not asked for again and again. */
    private fun unknown(c: Context) = c.getSharedPreferences("screenscraper-unknown-2", Context.MODE_PRIVATE)

    /** One game: what it has none of, or with [again] also anew what FITA got before. */
    private fun get(c: Context, g: Game, again: Boolean): Game {
        val found = look(c, g)
        // What lies in the player's own folder stays.
        val art = pictures(c, g, found, false) { kind -> g.art[kind].let { it == null || again && it.scheme == "file" } }
        if (again) Covers.unpick(c, g, art.keys)
        if (found.about.isNotEmpty() || found.facts.isNotEmpty()) Covers.tell(c, g, found.about, found.facts)
        return Game(g.system, g.file, g.rom, g.path, g.art + art, if (again) found.about.ifEmpty { g.about } else g.about.ifEmpty { found.about }, if (again) found.facts.ifEmpty { g.facts } else g.facts.ifEmpty { found.facts }, g.size)
    }

    fun one(c: Context, g: Game): Game = get(c, g, true).also { unknown(c).edit().remove(g.key).apply() }

    /**
     * Fetches what [want] lacks, as many at once as the account may. [each]
     * gets every game that is ready, one at a time; [tell] hears done, all
     * and found. Gives back what ended it early, or null.
     */
    fun fetch(c: Context, want: List<Game>, each: (Game) -> Unit, tell: (String, Int, Int, Int) -> Unit, stop: () -> Boolean): String? {
        val lines = try { relook(c) } catch (e: Sorry) { if (e.end) return e.message; 1 } catch (_: java.io.IOException) { lines(c) }
        val month = 30L * 86_400_000; val now = System.currentTimeMillis(); val lock = Any(); var next = 0; var done = 0; var found = 0; var bad = 0; var end: String? = null
        fun work() {
            while (true) {
                val g = synchronized(lock) { if (stop() || end != null || next >= want.size) return; want[next++].also { tell(it.system.name, done, want.size, found) } }
                if (now - unknown(c).getLong(g.key, 0) >= month) try {
                    val it = get(c, g, false); val new = it.art.size > g.art.size || it.about != g.about
                    synchronized(lock) { bad = 0; if (new) { found++; each(it) } }
                    if (!new) unknown(c).edit().putLong(g.key, now).apply()
                } catch (e: Sorry) { if (e.end) synchronized(lock) { end = end ?: e.message } else { synchronized(lock) { bad = 0 }; unknown(c).edit().putLong(g.key, now).apply() } }
                catch (e: java.io.IOException) { synchronized(lock) { if (++bad >= 2 + lines) end = end ?: "ScreenScraper can't be reached. Is there internet?" }; Thread.sleep(1500) }
                catch (e: Throwable) { synchronized(lock) { end = end ?: (e.message ?: "The artwork couldn't be kept.") } }
                synchronized(lock) { done++ }
            }
        }
        gate = java.util.concurrent.Semaphore(lines, true)
        // One more than may ask: it reads the next game's file while the others wait for the site.
        try { List(lines + 1) { kotlin.concurrent.thread(isDaemon = true, name = "fita-scraper") { work() } }.forEach { it.join() } } finally { gate = null }
        return end
    }

    private fun InputStream.most(limit: Int): ByteArray = use { from ->
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16)
        while (true) { val n = from.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > limit) throw Sorry("ScreenScraper sent too much.", false) }
        out.toByteArray()
    }

    /** Whether a picture is one. */
    fun picture(b: ByteArray) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }.outWidth > 0
}
