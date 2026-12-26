package app.mussi.fita

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Somewhere saves are kept for every device of the player's. */
interface Cloud {
    /** [id] is the place's own; [print] the fingerprint of what is in it, as [Cloud.print] makes it. */
    /** [way]: how the device it is from sorts its saves (SaveNames.place). */
    class Item(val id: String, val name: String, val print: String, val time: Long, val size: Long, val by: String, val way: String = "")
    val name: String
    fun print(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    /** Whether this game's saves can be kept there at all. */
    fun knows(system: String, stem: String): Boolean = true
    /** The saves of one game, one of each name, the newest. */
    fun list(system: String, stem: String): List<Item>
    fun get(item: Item): ByteArray
    fun put(system: String, stem: String, file: String, bytes: ByteArray, over: Item?, by: String, way: String = "")
}

/**
 * The player's Google Drive. FITA asks only for files it made itself, in a
 * folder called FITA Saves: it can't see anything else there. Signing in is
 * done on another screen with a short code, so no password is typed here.
 */
class Drive(private val app: App, private val at: Places = Places(), private val keep: (String?) -> Unit, private var refresh: String?) : Cloud {
    class App(val id: String, val secret: String)
    class Places(val auth: String = "https://oauth2.googleapis.com", val api: String = "https://www.googleapis.com")
    class Sorry(message: String, val out: Boolean = false) : Exception(message)
    /** What to show: type [code] at [address]. */
    class Code(val code: String, val address: String, internal val device: String, internal val wait: Long, internal val end: Long)

    override val name = "Google Drive"
    private var access: String? = null
    private var until = 0L
    private var folder: String? = null

    private class Answer(val code: Int, val body: ByteArray) {
        val json: JSONObject get() = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrDefault(JSONObject())
    }

    private fun call(url: String, method: String = "GET", type: String? = null, body: ByteArray? = null, signed: Boolean = true): Answer {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 25_000; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "FITA")
            if (signed) c.setRequestProperty("Authorization", "Bearer ${token()}")
            if (body != null) {
                // Not every Android sends PATCH; Google takes it by this name.
                c.requestMethod = "POST"; if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            return Answer(code, (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
        } catch (s: Sorry) { throw s } catch (_: Exception) { throw Sorry("Google Drive can't be reached.") } finally { c.disconnect() }
    }
    private fun e(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun form(vararg p: Pair<String, String>) = p.joinToString("&") { "${it.first}=${e(it.second)}" }.toByteArray()
    private fun ask(path: String, vararg p: Pair<String, String>) = call("${at.auth}/$path", "POST", "application/x-www-form-urlencoded", form(*p), signed = false)

    // ---- Signing in ------------------------------------------------------------

    fun begin(): Code {
        val a = ask("device/code", "client_id" to app.id, "scope" to "https://www.googleapis.com/auth/drive.file")
        if (a.code != 200) throw Sorry("Google didn't give a code (${a.json.optString("error").ifBlank { "${a.code}" }}).")
        val o = a.json
        return Code(o.getString("user_code"), o.optString("verification_url").ifBlank { o.optString("verification_uri") }, o.getString("device_code"), o.optLong("interval", 5).coerceAtLeast(1) * 1000, System.currentTimeMillis() + o.optLong("expires_in", 1800) * 1000)
    }

    /** Waits until the code was typed. False when [stop] says so. */
    fun finish(code: Code, stop: () -> Boolean): Boolean {
        var wait = code.wait
        while (System.currentTimeMillis() < code.end) {
            var left = wait; while (left > 0) { if (stop()) return false; Thread.sleep(minOf(200, left)); left -= 200 }
            val a = try { ask("token", "client_id" to app.id, "client_secret" to app.secret, "device_code" to code.device, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code") }
                catch (_: Sorry) { continue }
            if (a.code == 200) {
                if ("drive.file" !in a.json.optString("scope")) throw Sorry("Google Drive wasn't allowed. Sign in again and tick its box.")
                take(a.json); refresh = a.json.optString("refresh_token").ifBlank { throw Sorry("Google didn't let FITA stay signed in.") }
                keep(refresh); return true
            }
            when (a.json.optString("error")) {
                "authorization_pending" -> {}
                "slow_down" -> wait += 5000
                "access_denied" -> throw Sorry("You said no on the other screen.")
                "expired_token" -> break
                else -> throw Sorry("Google said no (${a.json.optString("error").ifBlank { "${a.code}" }}).")
            }
        }
        throw Sorry("The code is too old. Try again.")
    }

    private fun take(o: JSONObject) { access = o.getString("access_token"); until = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 120) * 1000 }

    @Synchronized private fun token(): String {
        access?.takeIf { System.currentTimeMillis() < until }?.let { return it }
        val r = refresh ?: throw Sorry("Sign in to Google Drive again.", out = true)
        val a = ask("token", "client_id" to app.id, "client_secret" to app.secret, "refresh_token" to r, "grant_type" to "refresh_token")
        if (a.code == 200) { take(a.json); return access!! }
        if (a.json.optString("error") == "invalid_grant") { refresh = null; keep(null); throw Sorry("Google signed FITA out. Sign in to Google Drive again.", out = true) }
        throw Sorry("Google didn't let FITA in (${a.code}).")
    }

    fun leave() { refresh?.let { runCatching { ask("revoke", "token" to it) } }; refresh = null; access = null; keep(null) }

    // ---- The files ----------------------------------------------------------------

    private fun good(a: Answer): JSONObject = when (a.code) {
        in 200..299 -> a.json
        401 -> { access = null; throw Sorry("Google Drive wants FITA to sign in again.") }
        403 -> throw Sorry(if ("storageQuotaExceeded" in String(a.body)) "Your Google Drive is full." else "Google Drive refused.")
        404 -> { folder = null; throw Sorry("The FITA Saves folder is gone from Google Drive. Try again.") }
        429 -> throw Sorry("Google Drive is busy.")
        else -> throw Sorry("Google Drive answered ${a.code}.")
    }

    private fun find(q: String) = good(call("${at.api}/drive/v3/files?" + String(form("q" to q, "orderBy" to "modifiedTime desc", "pageSize" to "200", "fields" to "files(id,name,size,modifiedTime,sha256Checksum,appProperties)")))).getJSONArray("files").let { a -> List(a.length()) { a.getJSONObject(it) } }

    private fun home(): String = folder ?: (find("appProperties has { key='fita' and value='folder' } and trashed=false").lastOrNull()?.getString("id") ?: good(call("${at.api}/drive/v3/files?fields=id", "POST", "application/json",
        JSONObject().put("name", "FITA Saves").put("mimeType", "application/vnd.google-apps.folder").put("appProperties", JSONObject().put("fita", "folder")).toString().toByteArray())).getString("id")).also { folder = it }

    /** Drive's own marks are short, so a game goes by a fingerprint of its name. */
    private fun mark(system: String, stem: String) = java.security.MessageDigest.getInstance("SHA-256").digest("$system/${stem.lowercase()}".toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    override fun list(system: String, stem: String) = find("'${home()}' in parents and appProperties has { key='game' and value='${mark(system, stem)}' } and trashed=false").map { o ->
        Cloud.Item(o.getString("id"), o.getString("name").substringAfter('/'), o.optString("sha256Checksum").lowercase(), runCatching { java.time.Instant.parse(o.getString("modifiedTime")).toEpochMilli() }.getOrDefault(0), o.optLong("size"),
            o.optJSONObject("appProperties")?.optString("by").orEmpty(), o.optJSONObject("appProperties")?.optString("way").orEmpty())
    }.distinctBy { it.name.lowercase() }

    override fun get(item: Cloud.Item): ByteArray {
        val a = call("${at.api}/drive/v3/files/${e(item.id)}?alt=media"); good(a)
        val made = java.security.MessageDigest.getInstance("SHA-256").digest(a.body).joinToString("") { "%02x".format(it) }
        if (item.print.isNotEmpty() && made != item.print) throw Sorry("The save didn't arrive whole.")
        return a.body
    }

    override fun put(system: String, stem: String, file: String, bytes: ByteArray, over: Cloud.Item?, by: String, way: String) {
        val about = JSONObject().put("name", "$system/$file").put("appProperties", JSONObject().put("game", mark(system, stem)).put("by", by.take(40)).put("way", way))
        if (over == null) about.put("parents", org.json.JSONArray().put(home()))
        val line = "fita-" + java.util.UUID.randomUUID()
        val body = java.io.ByteArrayOutputStream().apply {
            write("--$line\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$about\r\n--$line\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray()); write(bytes); write("\r\n--$line--\r\n".toByteArray())
        }.toByteArray()
        good(call("${at.api}/upload/drive/v3/files${if (over == null) "" else "/${e(over.id)}"}?uploadType=multipart&fields=id", if (over == null) "POST" else "PATCH", "multipart/related; boundary=$line", body))
    }
}
