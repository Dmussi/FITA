package app.mussi.fita

import app.mussi.fita.core.Twin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The player's Google Drive. FITA asks only for files it made itself, in a
 * folder called FITA Saves: it can't see anything else there. Each folder
 * in it is one the player keeps the same on their devices (core/Twin.kt). Signing in is
 * done on another screen with a short code, so no password is typed here.
 */
class Drive(private val app: App, private val at: Places = Places(), private val keep: (String?) -> Unit, private var refresh: String?) {
    class App(val id: String, val secret: String)
    class Places(val auth: String = "https://oauth2.googleapis.com", val api: String = "https://www.googleapis.com")
    class Sorry(message: String, val out: Boolean = false) : Exception(message)
    /** What to show: type [code] at [address]. */
    class Code(val code: String, val address: String, internal val device: String, internal val wait: Long, internal val end: Long)

    private var access: String? = null
    private var until = 0L

    private class Answer(val code: Int, val body: ByteArray) {
        val json: JSONObject get() = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrDefault(JSONObject())
    }

    private fun call(url: String, method: String = "GET", type: String? = null, body: ByteArray? = null, signed: Boolean = true, from: File? = null, foot: ByteArray? = null, into: File? = null): Answer {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = if (from != null || into != null) 90_000 else 25_000; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "FITA")
            if (signed) c.setRequestProperty("Authorization", "Bearer ${token()}")
            if (body != null) {
                // Not every Android sends PATCH; Google takes it by this name.
                c.requestMethod = "POST"; if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size.toLong() + (from?.length() ?: 0) + (foot?.size ?: 0)); c.outputStream.use { o -> o.write(body); from?.inputStream()?.use { it.copyTo(o) }; if (foot != null) o.write(foot) }
            }
            val code = c.responseCode
            if (into != null && code == 200) { c.inputStream.use { i -> into.outputStream().use { i.copyTo(it) } }; return Answer(code, ByteArray(0)) }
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
        404 -> throw Sorry("That is gone from Google Drive. Try again.")
        429 -> throw Sorry("Google Drive is busy.")
        else -> throw Sorry("Google Drive answered ${a.code}.")
    }

    /** Asks again when Google is only busy: many files go at once. */
    private fun sure(what: () -> Answer): Answer {
        var a = what(); var wait = 1000L
        repeat(4) {
            val busy = a.code == 429 || a.code >= 500 || a.code == 403 && "ateLimitExceeded" in String(a.body)
            if (a.code == 401) access = null else if (!busy) return a
            if (busy) { Thread.sleep(wait); wait *= 2 }
            a = what()
        }
        return a
    }

    private class Thing(val id: String, val name: String, val parent: String, val mark: String, val folder: Boolean, val print: String, val time: Long, val size: Long, val made: String, val tag: String)
    private fun thing(o: JSONObject) = o.optJSONObject("appProperties").let { m ->
        Thing(o.getString("id"), o.optString("name"), o.optJSONArray("parents")?.optString(0).orEmpty(), m?.optString("fita").orEmpty(), o.optString("mimeType") == DIR,
            o.optString("sha256Checksum").lowercase().ifEmpty { m?.optString("sum").orEmpty() }, runCatching { java.time.Instant.parse(o.getString("modifiedTime")).toEpochMilli() }.getOrDefault(0), o.optLong("size"), o.optString("createdTime"), m?.optString("tag").orEmpty())
    }

    /** Everything FITA ever put there, the oldest first. */
    private fun all(): List<Thing> {
        val all = ArrayList<Thing>(); var page = ""
        do {
            val o = good(sure { call("${at.api}/drive/v3/files?" + String(form("q" to "trashed=false", "pageSize" to "1000", "fields" to "nextPageToken,files($FIELDS)", *(if (page.isEmpty()) emptyArray() else arrayOf("pageToken" to page))))) })
            o.getJSONArray("files").let { a -> for (i in 0 until a.length()) all += thing(a.getJSONObject(i)) }
            page = o.optString("nextPageToken")
        } while (page.isNotEmpty())
        return all.sortedBy { it.made }
    }

    private fun folder(name: String, parent: String?, mark: String, tag: String? = null): String = good(sure { call("${at.api}/drive/v3/files?fields=id", "POST", "application/json",
        JSONObject().put("name", name).put("mimeType", DIR).put("appProperties", JSONObject().put("fita", mark).apply { if (tag != null) put("tag", tag) }).apply { if (parent != null) put("parents", JSONArray().put(parent)) }.toString().toByteArray()) }).getString("id")

    /** A folder the player's devices share. [id] is Drive's own, [tag] the one the player sees. */
    class Shared(val id: String, val name: String, val tag: String)
    fun shared(): List<Shared> = all().filter { it.folder && it.mark == "twin" }.map { Shared(it.id, it.name, it.tag.ifEmpty { app.mussi.fita.core.Twin.tag(it.id) }) }
    fun share(name: String, tag: String): Shared {
        val all = all()
        // Another device may have just made it.
        all.firstOrNull { it.folder && it.mark == "twin" && it.tag.equals(tag, true) }?.let { return Shared(it.id, it.name, it.tag) }
        return Shared(folder(name, all.firstOrNull { it.folder && it.mark == "folder" }?.id ?: folder("FITA Saves", null, "folder"), "twin", tag), name, tag)
    }

    private fun trash(id: String) { val a = sure { call("${at.api}/drive/v3/files/${e(id)}?fields=id", "PATCH", "application/json", "{\"trashed\":true}".toByteArray()) }; if (a.code != 404) good(a) }
    private fun gone(id: String): Boolean { val a = sure { call("${at.api}/drive/v3/files/${e(id)}?fields=trashed") }; return a.code == 404 || good(a).optBoolean("trashed") }

    /** One shared folder as [Twin] sees it. */
    fun far(id: String): Twin.Far = object : Twin.Far {
        private val dirs = java.util.concurrent.ConcurrentHashMap<String, String>()
        override fun all(): List<Twin.Node> {
            val all = this@Drive.all()
            if (all.none { it.id == id } && gone(id)) throw Sorry("This folder was deleted from Google Drive. Remove it here, or add it again.")
            val within = all.groupBy { it.parent }; val files = ArrayList<Twin.Node>(); dirs[""] = id
            fun look(dir: String, at: String, deep: Int) {
                for (t in within[dir].orEmpty()) if (t.folder) { if (deep < 40) { dirs.putIfAbsent((at + t.name).lowercase(), t.id); look(t.id, "$at${t.name}/", deep + 1) } }
                    else if (t.print.isNotEmpty()) files += Twin.Node(t.id, at + t.name, t.print, t.time, t.size)
            }
            look(id, "", 0)
            return files
        }
        /** Made on the way. One at a time, so there is one of each. */
        @Synchronized private fun dir(path: String): String = dirs[path.lowercase()] ?: folder(path.substringAfterLast('/'), dir(path.substringBeforeLast('/', "")), "in").also { dirs[path.lowercase()] = it }

        override fun get(node: Twin.Node, to: File): String { good(sure { call("${at.api}/drive/v3/files/${e(node.id)}?alt=media", into = to) }); return Twin.print(to) }
        override fun put(path: String, from: File, print: String, time: Long, over: Twin.Node?): Twin.Node {
            val about = JSONObject().put("name", path.substringAfterLast('/')).put("modifiedTime", java.time.Instant.ofEpochMilli(time).toString()).put("appProperties", JSONObject().put("sum", print))
            if (over == null) about.put("parents", JSONArray().put(dir(path.substringBeforeLast('/', ""))))
            val line = "fita-" + java.util.UUID.randomUUID()
            val head = "--$line\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$about\r\n--$line\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray(); val foot = "\r\n--$line--\r\n".toByteArray()
            val t = thing(good(sure { call("${at.api}/upload/drive/v3/files${if (over == null) "" else "/${e(over.id)}"}?uploadType=multipart&fields=${e(FIELDS)}", if (over == null) "POST" else "PATCH", "multipart/related; boundary=$line", head, from = from, foot = foot) }))
            return Twin.Node(t.id, path, t.print.ifEmpty { print }, t.time, t.size)
        }
        // Into Drive's own trash, for 30 days.
        override fun drop(node: Twin.Node) = trash(node.id)
        override fun gone(id: String) = this@Drive.gone(id)
    }

    private companion object {
        const val DIR = "application/vnd.google-apps.folder"
        const val FIELDS = "id,name,mimeType,parents,size,createdTime,modifiedTime,sha256Checksum,appProperties"
    }
}
