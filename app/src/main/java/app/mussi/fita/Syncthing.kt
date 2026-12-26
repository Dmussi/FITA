package app.mussi.fita

import app.mussi.fita.core.SaveNames
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** Asks a Syncthing how far it is: FITA's own (SyncEngine), or the app's on this device. */
class Syncthing(private val line: Line) {
    /** Something to tell the player. */
    class Sorry(message: String) : Exception(message)
    class Folder(val id: String, val name: String, val path: String, val devices: Set<String>, val paused: Boolean = false, val type: String = "", val versions: String = "")
    /** [left] bytes are still to come, in [items] files. */
    class Need(val left: Long, val items: Long)

    /** How it is reached. */
    interface Line { fun ask(what: String, method: String = "GET", body: String? = null, wait: Int = 4000): ByteArray }

    /**
     * The Syncthing app. FITA only ever talks to 127.0.0.1. Syncthing makes
     * its own certificate there, which no one vouches for, so FITA remembers it
     * when it is connected: another app that took Syncthing's place would have
     * another one, and is never given the key.
     */
    class App(private val key: String, private val base: String, private val print: String?) : Line {
        override fun ask(what: String, method: String, body: String?, wait: Int): ByteArray {
            val c = URL("$base/rest/$what").openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
            try {
                if (c is HttpsURLConnection) { c.sslSocketFactory = context(Pin(print ?: throw Sorry("Connect Syncthing again."))).socketFactory; c.setHostnameVerifier { h, _ -> h == HOST } }
                c.connectTimeout = 1500; c.readTimeout = wait; c.instanceFollowRedirects = false
                c.setRequestProperty("X-API-Key", key)
                if (method == "POST") { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close() }
                return when (val code = c.responseCode) {
                    200 -> c.inputStream.use { it.readBytes() }
                    401, 403 -> throw Sorry("Syncthing doesn't know that key.")
                    else -> throw Sorry("Syncthing answered $code.")
                }
            } catch (s: Sorry) { throw s }
            catch (_: javax.net.ssl.SSLException) { throw Sorry("This isn't the Syncthing FITA was connected to. Connect it again.") }
            catch (_: Exception) { throw Sorry("Syncthing isn't running.") } finally { c.disconnect() }
        }
    }

    private class Pin(val print: String?) : X509TrustManager {
        var seen: String? = null
        override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) = throw java.security.cert.CertificateException()
        override fun checkServerTrusted(c: Array<out X509Certificate>, a: String?) {
            val now = MessageDigest.getInstance("SHA-256").digest(c[0].encoded).joinToString("") { "%02x".format(it) }
            if (print != null && print != now) throw java.security.cert.CertificateException("another certificate")
            seen = now
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun ask(what: String, post: Boolean = false, wait: Int = 4000): String = line.ask(what, if (post) "POST" else "GET", null, wait).toString(Charsets.UTF_8)
    private fun e(s: String) = URLEncoder.encode(s, "UTF-8")

    fun me(): String = JSONObject(ask("system/status")).getString("myID")

    fun folders(paused: Boolean = false): List<Folder> = JSONArray(ask("config/folders")).let { a -> List(a.length()) { a.getJSONObject(it) } }.filter { paused || !it.optBoolean("paused") }.map { o ->
        val d = o.optJSONArray("devices")
        Folder(o.getString("id"), o.optString("label").ifBlank { o.getString("id") }, o.optString("path"), (0 until (d?.length() ?: 0)).map { d!!.getJSONObject(it).getString("deviceID") }.toSet(),
            o.optBoolean("paused"), o.optString("type"), o.optJSONObject("versioning")?.optString("type").orEmpty())
    }
    /** The folders that hold any of [paths]. */
    fun folders(paths: List<String>) = folders().filter { f -> paths.any { SaveNames.touches(f.path, it) } }

    /** The other devices' names, by number. */
    fun names(): Map<String, String> = JSONArray(ask("config/devices")).let { a -> List(a.length()) { a.getJSONObject(it) } }.associate { it.getString("deviceID") to it.optString("name").ifBlank { it.getString("deviceID").take(7) } }
    /** Those connected now. */
    fun online(): Set<String> = JSONObject(ask("system/connections")).getJSONObject("connections").let { o -> o.keys().asSequence().filter { o.getJSONObject(it).optBoolean("connected") }.toSet() }

    /** What [device] still lacks of a folder; this one when it is null. */
    fun need(folder: Folder, device: String? = null): Need = JSONObject(ask("db/completion?folder=${e(folder.id)}" + if (device == null) "" else "&device=${e(device)}")).let {
        Need(it.optLong("needBytes"), it.optLong("needItems") + it.optLong("needDeletes"))
    }
    /** Look at the folder now, instead of when its time comes. */
    fun look(folder: Folder) { ask("db/scan?folder=${e(folder.id)}", post = true, wait = 30_000) }

    // ---- FITA's own only: it is set up from here too ------------------------------

    private fun send(method: String, what: String, body: JSONObject? = null) { line.ask(what, method, body?.toString(), 15_000) }

    /** How it is set: only what [o] names changes. */
    fun options(o: JSONObject) = send("PATCH", "config/options", o)
    /** Other people's servers help devices find each other, and pass files on, locked. */
    fun away(): Boolean = JSONObject(ask("config/options")).let { it.optBoolean("globalAnnounceEnabled") || it.optBoolean("relaysEnabled") }
    fun away(on: Boolean) = options(JSONObject().put("globalAnnounceEnabled", on).put("relaysEnabled", on).put("natEnabled", on))
    fun call(device: String, name: String) = send("PATCH", "config/devices/$device", JSONObject().put("name", name))
    fun add(device: String, name: String) = send("POST", "config/devices", JSONObject().put("deviceID", device).put("name", name))
    fun drop(device: String) = send("DELETE", "config/devices/$device")

    fun add(id: String, name: String, path: String, type: String, versions: String, devices: Collection<String>) = send("POST", "config/folders", JSONObject().put("id", id).put("label", name).put("path", path)
        .put("type", type).put("versioning", versioning(versions)).put("ignorePerms", true).put("devices", JSONArray(devices.map { JSONObject().put("deviceID", it) })))
    /** Syncthing's own ways of keeping files that were replaced or deleted, as its page sets them. */
    private fun versioning(type: String) = JSONObject().put("type", type).put("params", when (type) {
        "trashcan" -> JSONObject().put("cleanoutDays", "14"); "simple" -> JSONObject().put("keep", "5").put("cleanoutDays", "0"); "staggered" -> JSONObject().put("maxAge", "31536000"); else -> JSONObject() })
    fun versions(folder: Folder, type: String) = change(folder, JSONObject().put("versioning", versioning(type)))
    /** Only what [o] names changes. */
    fun change(folder: Folder, o: JSONObject) = send("PATCH", "config/folders/${e(folder.id)}", o)
    fun change(device: String, o: JSONObject) = send("PATCH", "config/devices/$device", o)
    fun paused(): Set<String> = JSONArray(ask("config/devices")).let { a -> List(a.length()) { a.getJSONObject(it) } }.filter { it.optBoolean("paused") }.mapTo(HashSet()) { it.getString("deviceID") }
    /** A new folder's ID, the way Syncthing makes them. */
    fun fresh(): String = JSONObject(ask("svc/random/string?length=10")).getString("random").lowercase().let { it.take(5) + "-" + it.drop(5) }
    fun drop(folder: Folder) = send("DELETE", "config/folders/${e(folder.id)}")
    fun share(folder: Folder, device: String, on: Boolean) {
        val o = JSONObject(ask("config/folders/${e(folder.id)}")); val d = o.getJSONArray("devices")
        val left = (0 until d.length()).map { d.getJSONObject(it) }.filter { it.getString("deviceID") != device }
        send("PUT", "config/folders/${e(folder.id)}", o.put("devices", JSONArray(if (on) left + JSONObject().put("deviceID", device) else left)))
    }

    /** What is wrong with a folder, or null. */
    fun trouble(folder: Folder): String? = JSONObject(ask("db/status?folder=${e(folder.id)}")).let { o -> o.optString("error").ifBlank { null } ?: o.optInt("errors").takeIf { it > 0 }?.let { "$it ${if (it == 1) "file" else "files"} can't be synced" } }
    /** How much of everything shared with it a device has, of 100. */
    fun done(device: String): Double = JSONObject(ask("db/completion?device=${e(device)}")).optDouble("completion", 0.0)

    /** Devices that asked to connect, and their names. */
    fun asking(): Map<String, String> = JSONObject(ask("cluster/pending/devices")).let { o -> o.keys().asSequence().associateWith { o.getJSONObject(it).optString("name").ifBlank { it.take(7) } } }
    fun refuse(device: String) = send("DELETE", "cluster/pending/devices?device=${e(device)}")
    class Offer(val id: String, val name: String, val device: String)
    fun offers(): List<Offer> = JSONObject(ask("cluster/pending/folders")).let { o -> o.keys().asSequence().toList().flatMap { id ->
        val by = o.getJSONObject(id).getJSONObject("offeredBy"); by.keys().asSequence().map { d -> Offer(id, by.getJSONObject(d).optString("label").ifBlank { id }, d) }.toList() } }
    fun refuse(offer: Offer) = send("DELETE", "cluster/pending/folders?folder=${e(offer.id)}&device=${e(offer.device)}")
    /** Every device heard on this network, known or not. */
    fun near(): Set<String> = JSONObject(ask("system/discovery")).keys().asSequence().toSet()
    /** A device's number as Syncthing writes it, or null when it isn't one. */
    fun number(typed: String): String? = JSONObject(ask("svc/deviceid?id=${e(typed.trim())}")).optString("id").ifBlank { null }
    fun healthy() = runCatching { "OK" in ask("noauth/health", wait = 1500) }.getOrDefault(false)
    fun leave() { runCatching { send("POST", "system/shutdown") } }

    companion object {
        private const val HOST = "127.0.0.1"
        private fun context(pin: Pin) = SSLContext.getInstance("TLS").apply { init(null, arrayOf(pin), null) }

        /** Connects for the first time: what to remember, address and certificate. */
        fun meet(key: String, port: Int = 8384): Pair<Syncthing, Pair<String, String?>> {
            for (kind in listOf("https", "http")) {
                val pin = Pin(null); val base = "$kind://$HOST:$port"
                // Without the key: is it Syncthing at all?
                val healthy = runCatching {
                    val c = URL("$base/rest/noauth/health").openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
                    try {
                        if (c is HttpsURLConnection) { c.sslSocketFactory = context(pin).socketFactory; c.setHostnameVerifier { h, _ -> h == HOST } }
                        c.connectTimeout = 1500; c.readTimeout = 3000; c.instanceFollowRedirects = false
                        c.responseCode == 200 && "OK" in c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    } finally { c.disconnect() }
                }.getOrDefault(false)
                if (healthy) return Syncthing(App(key, base, pin.seen)).also { it.me() } to (base to pin.seen)
            }
            throw Sorry("Syncthing isn't running. Open it, then try again.")
        }
    }
}
