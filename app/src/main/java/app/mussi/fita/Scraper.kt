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
    class Sorry(message: String, val end: Boolean = true) : Exception(message)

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
        prefs(c).edit().putString("user", user).putString("pass", closed(pass)).apply()
        return o.optString("maxrequestsperday").toIntOrNull() ?: 0
    }

    // ---- Asking ------------------------------------------------------------------

    /** What is asked holds the password, so no address ever goes into a message or a log. */
    private fun <T> open(address: String, read: (HttpURLConnection) -> T): T {
        val at = URL(address); if (at.protocol != "https") throw Sorry("ScreenScraper's address isn't secure.")
        val c = at.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12_000; c.readTimeout = 40_000; c.setRequestProperty("User-Agent", "FITA")
            val code = c.responseCode
            if (code != 200) {
                val said = runCatching { String(c.errorStream.most(4096), Charsets.UTF_8) }.getOrDefault("")
                throw ScreenScraper.refusal(code, said)?.let { Sorry(it) } ?: Sorry("ScreenScraper doesn't know this game.", false)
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

    fun look(c: Context, g: Game): Found {
        val with = mutableListOf("systemeid" to "${ScreenScraper.systems.getValue(g.system.id)}", "romtype" to "rom", "romnom" to g.file)
        sum(c, g)?.let { with += "crc" to it.first; with += "romtaille" to "${it.second}" }
        return read(ask(c, "jeuInfos.php", with), g.file)
    }

    fun read(json: String, file: String): Found {
        val o = JSONObject(json).optJSONObject("response")?.optJSONObject("jeu") ?: throw Sorry("ScreenScraper doesn't know this game.", false)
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

    // ---- Getting -----------------------------------------------------------------

    /** Games with something missing that ScreenScraper may have. */
    fun missing(library: List<Game>) = library.filter { it.system.id in ScreenScraper.systems && listOf("covers", "spines", "physicalmedia", "titlescreens").any { k -> it.art[k] == null } }

    /** Those it didn't know, so they are not asked for again and again. */
    private fun unknown(c: Context) = c.getSharedPreferences("screenscraper-unknown", Context.MODE_PRIVATE)

    /** One game: what it has none of, or with [again] also anew what FITA got before. */
    private fun get(c: Context, g: Game, again: Boolean): Game {
        val found = look(c, g); val regions = ScreenScraper.regions(g.file); val art = HashMap<String, Uri>()
        for (kind in ScreenScraper.kinds.keys) {
            // What lies in the player's own folder stays.
            if (g.art[kind]?.let { !again || it.scheme != "file" } == true) continue
            val m = ScreenScraper.pick(found.media, kind, regions) ?: continue
            val b = try { open(m.url + "&maxwidth=1000&maxheight=1000") { it.inputStream.most(14 shl 20) } } catch (e: Sorry) { if (e.end) throw e else continue }
            Covers.save(c, g, kind, b)?.let { art[kind] = it }
        }
        if (found.about.isNotEmpty() || found.facts.isNotEmpty()) Covers.tell(c, g, found.about, found.facts)
        return Game(g.system, g.file, g.rom, g.path, g.art + art, if (again) found.about.ifEmpty { g.about } else g.about.ifEmpty { found.about }, if (again) found.facts.ifEmpty { g.facts } else g.facts.ifEmpty { found.facts })
    }

    fun one(c: Context, g: Game): Game = get(c, g, true).also { unknown(c).edit().remove(g.key).apply() }

    /**
     * Fetches what [want] lacks, one game after the other, as ScreenScraper
     * asks. [each] gets every game that is ready; [tell] hears done, all and
     * found. Gives back what ended it early, or null.
     */
    fun fetch(c: Context, want: List<Game>, each: (Game) -> Unit, tell: (String, Int, Int, Int) -> Unit, stop: () -> Boolean): String? {
        var found = 0; var bad = 0; val month = 30L * 86_400_000; val now = System.currentTimeMillis()
        for ((i, g) in want.withIndex()) {
            if (stop()) return null
            tell(g.system.name, i, want.size, found)
            if (now - unknown(c).getLong(g.key, 0) < month) continue
            try { val it = get(c, g, false); bad = 0; if (it.art.size > g.art.size || it.about != g.about) { found++; each(it) } else unknown(c).edit().putLong(g.key, now).apply() }
            catch (e: Sorry) { if (e.end) return e.message; bad = 0; unknown(c).edit().putLong(g.key, now).apply() }
            catch (e: java.io.IOException) { if (++bad >= 3) return "ScreenScraper can't be reached. Is there internet?"; Thread.sleep(1500) }
        }
        return null
    }

    private fun InputStream.most(limit: Int): ByteArray = use { from ->
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16)
        while (true) { val n = from.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > limit) throw Sorry("ScreenScraper sent too much.", false) }
        out.toByteArray()
    }

    /** Whether a picture is one. */
    fun picture(b: ByteArray) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }.outWidth > 0
}
