package app.mussi.fita

import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.RommNames
import app.mussi.fita.core.SaveNames
import app.mussi.fita.core.Systems
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * The player's own RomM server. FITA is let in with a code and gets a key of
 * its own, which RomM can take back at any time: no password is typed here.
 */
class Romm(val base: String, private val key: String, private val known: (String, String) -> Int? = { _, _ -> null }) : Cloud {
    class Sorry(message: String, val code: Int = 0) : Exception(message)
    class Shelf(val ids: List<Int>, val system: GameSystem, val count: Int)
    class Part(val id: Int, val name: String, val size: Long)
    /** [many]: a folder of files, not one. */
    class Rom(val id: Int, val name: String, val file: String, val system: GameSystem, val size: Long, val about: String, val cover: String, val picture: String, val many: Boolean)
    /** [seen] counts also those FITA can't show, to know where the next page starts. */
    class Page(val roms: List<Rom>, val seen: Int, val total: Int)
    /** What to show: type [code] at [address]. */
    class Code(val code: String, val address: String, internal val device: String, internal val wait: Long, internal val end: Long)
    class Pass(val key: String, val id: Int, val saves: Boolean)

    override val name = "RomM"

    private fun json(path: String): String = open(base, path, key) { String(it.inputStream.readBytes(), Charsets.UTF_8) }

    // ---- The games -------------------------------------------------------------

    @Volatile private var kept: List<Shelf>? = null
    private fun words(o: JSONObject, name: String) = if (o.isNull(name)) "" else o.optString(name)

    fun shelves(): List<Shelf> {
        val a = JSONArray(json("/api/platforms")); val found = LinkedHashMap<GameSystem, MutableList<JSONObject>>()
        for (i in 0 until a.length()) a.getJSONObject(i).let { o -> RommNames.system(words(o, "slug"), words(o, "fs_slug"))?.let { found.getOrPut(it) { ArrayList() } += o } }
        return found.map { (s, all) -> Shelf(all.map { it.getInt("id") }, s, all.sumOf { it.optInt("rom_count") }) }.filter { it.count > 0 }
            .sortedBy { Systems.all.indexOf(it.system) }.also { kept = it }
    }

    fun roms(shelf: Shelf?, search: String, from: Int, most: Int = 60): Page {
        val more = shelf?.ids.orEmpty().joinToString("") { "&platform_ids=$it" } + if (search.isBlank()) "" else "&search_term=${e(search)}"
        val o = JSONObject(json("/api/roms?limit=$most&offset=$from&order_by=name&order_dir=asc&with_char_index=false&with_rom_id_index=false&with_filter_values=false&with_provider_metadata=false$more"))
        val a = o.getJSONArray("items")
        return Page((0 until a.length()).mapNotNull { rom(a.getJSONObject(it)) }, a.length(), if (o.isNull("total")) from + a.length() else o.optInt("total"))
    }

    private fun rom(o: JSONObject): Rom? {
        val system = RommNames.system(words(o, "platform_slug"), words(o, "platform_fs_slug")) ?: return null
        val file = words(o, "fs_name")
        if (file.isBlank() || o.optBoolean("missing_from_fs") || !o.optBoolean("has_file_on_disk", true)) return null
        val many = o.optBoolean("has_multiple_files") || o.optBoolean("has_nested_single_file")
        if (!many && !Systems.accepts(system, file)) return null
        val small = words(o, "path_cover_small"); val large = words(o, "path_cover_large")
        return Rom(o.getInt("id"), words(o, "name").ifBlank { SaveNames.stem(file) }, file, system, o.optLong("fs_size_bytes"), words(o, "summary"), small.ifBlank { large }, large.ifBlank { small }, many)
    }

    /** The files of a game that is a folder. Updates and extras stay behind. */
    fun parts(rom: Rom): List<Part> {
        val a = JSONObject(json("/api/roms/${rom.id}")).optJSONArray("files") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("missing_from_fs") && words(it, "category").lowercase() in setOf("", "game") }
            .map { Part(it.getInt("id"), words(it, "file_name"), it.optLong("file_size_bytes")) }.filter { it.name.isNotBlank() }
    }

    /** Writes a file into [to]. False when [stop] said so; throws when it didn't come whole. */
    fun download(rom: Rom, part: Part?, to: OutputStream, tell: (Long) -> Unit, stop: () -> Boolean): Boolean =
        open(base, "/api/roms/${rom.id}/content/${e(part?.name ?: rom.file)}${if (part == null) "" else "?file_ids=${part.id}"}", key, wait = 60_000) { c ->
            val whole = c.contentLengthLong.let { if (it >= 0) it else part?.size ?: rom.size }
            val b = ByteArray(1 shl 17); var done = 0L
            c.inputStream.use { s -> while (true) { if (stop()) return@open false; val n = s.read(b); if (n < 0) break; try { to.write(b, 0, n) } catch (x: java.io.IOException) { throw Sorry(if ("ENOSPC" in x.message.orEmpty()) "There is no room for this game." else "The game can't be written to your ROM folder.") }; done += n; tell(done) } }
            if (whole > 0 && done != whole) throw Sorry("The game didn't arrive whole. Try again.")
            if (done == 0L) throw Sorry("RomM sent an empty file.")
            true
        }

    fun picture(path: String): ByteArray = open(base, (if (path.startsWith("/")) path else "/assets/romm/resources/$path").replace(" ", "%20"), key) { it.inputStream.most(12 shl 20) }

    // ---- The saves ---------------------------------------------------------------

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }
    /** RomM tells saves apart by this. */
    override fun print(bytes: ByteArray) = md5(bytes)

    private val found = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, String>>()
    private val missed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** The ROM there for a game here, and its file's name. The same file, not only the same title. */
    private fun match(system: String, stem: String): Pair<Int, String>? {
        val at = "$system/${stem.lowercase()}"
        found[at]?.let { return it }
        known(system, stem)?.let { id -> try { return (id to words(JSONObject(json("/api/roms/$id")), "fs_name")).also { found[at] = it } } catch (s: Sorry) { if (s.code != 404) throw s } }
        if (System.currentTimeMillis() - (missed[at] ?: 0) < 600_000) return null
        val shelf = (kept ?: shelves()).firstOrNull { it.system.id == system }
        val title = stem.substringBefore('(').substringBefore('[').trim().ifEmpty { stem }
        val rom = if (shelf == null) null else roms(shelf, title, 0, 100).roms.firstOrNull { (if (it.many) it.file else SaveNames.stem(it.file)).equals(stem, true) }
        if (rom == null) { missed[at] = System.currentTimeMillis(); return null }
        return (rom.id to rom.file).also { found[at] = it }
    }
    override fun knows(system: String, stem: String) = match(system, stem) != null

    override fun list(system: String, stem: String): List<Cloud.Item> {
        val (id, file) = match(system, stem) ?: return emptyList()
        val a = JSONArray(json("/api/saves?rom_id=$id"))
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("missing_from_fs") && it.optLong("file_size_bytes") in 1..BIG }.map { o ->
            Cloud.Item(o.getInt("id").toString(), RommNames.save(words(o, "file_name"), file, stem), words(o, "content_hash").lowercase(), time(words(o, "updated_at")), o.optLong("file_size_bytes"), words(o, "emulator"))
        }.sortedByDescending { it.time }.distinctBy { it.name.lowercase() }
            // Saves from an older RomM have no fingerprint: made here.
            .map { i -> if (i.print.isNotEmpty()) i else Cloud.Item(i.id, i.name, md5(bytes(i.id)), i.time, i.size, i.by) }
    }
    private fun time(s: String) = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrElse { runCatching { java.time.LocalDateTime.parse(s).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() }.getOrDefault(0) }
    private fun bytes(id: String) = open(base, "/api/saves/$id/content", key) { it.inputStream.most(BIG.toInt()) }
    override fun get(item: Cloud.Item) = bytes(item.id).also { if (md5(it) != item.print) throw Sorry("The save didn't arrive whole.") }

    /** Always beside the ones there: RomM keeps the older saves. */
    override fun put(system: String, stem: String, file: String, bytes: ByteArray, over: Cloud.Item?, by: String) {
        val (id, _) = match(system, stem) ?: throw Sorry("RomM doesn't have this game.")
        val line = "fita-" + java.util.UUID.randomUUID()
        val body = java.io.ByteArrayOutputStream().apply {
            write("--$line\r\nContent-Disposition: form-data; name=\"saveFile\"; filename=\"${file.replace("\"", "%22")}\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()); write(bytes); write("\r\n--$line--\r\n".toByteArray())
        }.toByteArray()
        open(base, "/api/saves?rom_id=$id&slot=autosave&overwrite=true", key, "multipart/form-data; boundary=$line", body) { it.inputStream.readBytes() }
    }

    /** RomM forgets this device's key. */
    fun leave(id: Int) { if (id > 0) runCatching { open(base, "/api/client-tokens/$id", key, method = "DELETE") {} } }

    companion object {
        private const val BIG = 32L shl 20
        private fun e(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        private fun InputStream.most(n: Int): ByteArray = use { s ->
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 15)
            while (true) { val r = s.read(b); if (r < 0) break; out.write(b, 0, r); if (out.size() > n) throw Sorry("That file is too big.") }
            out.toByteArray()
        }

        /** The key goes to the player's own server and nowhere else: a redirect isn't followed. */
        private fun <T> open(base: String, path: String, key: String? = null, type: String? = null, body: ByteArray? = null, method: String? = null, wait: Int = 25_000, use: (HttpURLConnection) -> T): T {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 7000; c.readTimeout = wait; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "FITA"); c.setRequestProperty("Accept-Encoding", "identity")
                if (key != null) c.setRequestProperty("Authorization", "Bearer $key")
                if (method != null) c.requestMethod = method
                if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
                val code = c.responseCode
                if (code in 200..299) return use(c)
                val says = runCatching { JSONObject(String(c.errorStream.most(1 shl 16), Charsets.UTF_8)).optString("detail") }.getOrDefault("")
                throw Sorry(when (code) {
                    400 -> says.ifBlank { "RomM didn't understand." }
                    401 -> "RomM doesn't let FITA in any more. Sign in again."
                    403 -> if (key == null) "RomM said no." else "Your RomM account doesn't allow this."
                    404 -> "RomM doesn't have that."
                    in 300..399 -> "The server sends FITA somewhere else. Use the address your browser ends up at."
                    429 -> "Too many tries. Wait a minute."
                    in 500..599 -> "RomM has a problem right now ($code)."
                    else -> "RomM answered $code."
                }, code)
            } catch (s: Sorry) { throw s }
            catch (_: javax.net.ssl.SSLException) { throw Sorry("The server's https doesn't work: its certificate isn't one this device trusts.") }
            catch (_: java.net.UnknownHostException) { throw Sorry("There is no server at that address.") }
            catch (_: java.io.IOException) { throw Sorry("Your RomM server can't be reached.") }
            finally { c.disconnect() }
        }

        // ---- Signing in --------------------------------------------------------------

        /** The server at what was typed: its address and RomM's version. */
        fun meet(typed: String): Pair<String, String> {
            val all = RommNames.addresses(typed)
            if (all.isEmpty()) throw Sorry(if (typed.trim().startsWith("http://", true)) "Outside your home network the address must start with https." else "That isn't an address.")
            var wrong: Sorry? = null
            for (a in all) try {
                val o = open(a, "/api/heartbeat", wait = 10_000) { runCatching { JSONObject(String(it.inputStream.most(4 shl 20), Charsets.UTF_8)) }.getOrNull() }
                return a to (o?.optJSONObject("SYSTEM")?.optString("VERSION")?.takeIf { it.isNotBlank() } ?: throw Sorry("There is a server, but it isn't RomM."))
            } catch (s: Sorry) { if (wrong == null || wrong.code == 0) wrong = s }
            throw wrong!!
        }

        private val WANT = listOf("roms.read", "platforms.read", "assets.read", "assets.write")
        /** A code to approve in RomM. Null: this RomM is older and gives out codes itself. */
        fun begin(base: String, device: String, name: String): Code? {
            val body = JSONObject().put("client_device_identifier", device).put("name", name.take(200)).put("client", "FITA").put("platform", "android").put("requested_scopes", JSONArray(WANT)).toString().toByteArray()
            val o = try { open(base, "/api/auth/device/init", type = "application/json", body = body) { JSONObject(String(it.inputStream.readBytes(), Charsets.UTF_8)) } }
                catch (s: Sorry) { if (s.code == 404 || s.code == 405 || s.code == 403) return null else throw s }
            val code = o.getString("user_code")
            // RomM's page has no field for the code: it takes it from the link.
            val link = base + o.optString("verification_path_complete").ifBlank { o.optString("verification_path", "/pair/device") + "?user_code=" + code }
            return Code(if (code.length == 8) code.take(4) + "-" + code.drop(4) else code, link, o.getString("device_code"), o.optLong("interval", 5).coerceAtLeast(1) * 1000, System.currentTimeMillis() + o.optLong("expires_in", 600) * 1000)
        }

        /** Waits until it was approved. Null when [stop] says so. */
        fun finish(base: String, code: Code, stop: () -> Boolean): Pass? {
            var wait = code.wait + 250
            while (System.currentTimeMillis() < code.end) {
                var left = wait; while (left > 0) { if (stop()) return null; Thread.sleep(minOf(200, left)); left -= 200 }
                try {
                    val o = open(base, "/api/auth/device/token", type = "application/json", body = JSONObject().put("device_code", code.device).toString().toByteArray()) { JSONObject(String(it.inputStream.readBytes(), Charsets.UTF_8)) }
                    return pass(o, o.getString("access_token"))
                } catch (s: Sorry) {
                    if (s.code == 0 || s.code >= 500 || s.message == "authorization_pending") continue
                    if (s.code == 429 || s.message == "slow_down") { wait += 5000; continue }
                    throw when (s.message) { "access_denied" -> Sorry("You said no in RomM."); "expired_token" -> Sorry("The code is too old. Try again."); else -> s }
                }
            }
            throw Sorry("The code is too old. Try again.")
        }

        /** With a code that RomM's own page shows. */
        fun trade(base: String, code: String): Pass {
            val o = try { open(base, "/api/client-tokens/exchange", type = "application/json", body = JSONObject().put("code", code.filter { it.isLetterOrDigit() }.uppercase()).toString().toByteArray()) { JSONObject(String(it.inputStream.readBytes(), Charsets.UTF_8)) } }
                catch (s: Sorry) { throw if (s.code == 404) Sorry("That code is wrong or too old. RomM's codes last one minute.") else s }
            return pass(o, o.getString("raw_token"))
        }
        private fun pass(o: JSONObject, key: String): Pass {
            val may = o.optJSONArray("scopes")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            if ("roms.read" !in may || "platforms.read" !in may) throw Sorry("RomM didn't allow FITA to see your games. Sign in again and leave ROMs and platforms ticked.")
            return Pass(key, o.optInt("id"), "assets.read" in may && "assets.write" in may)
        }
    }
}
