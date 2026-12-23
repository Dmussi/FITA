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

/**
 * Asks the Syncthing on this device how far it is. It only ever talks to
 * 127.0.0.1. Syncthing makes its own certificate there, which no one vouches
 * for, so FITA remembers it when it is connected: another app that took
 * Syncthing's place would have another one, and is never given the key.
 */
class Syncthing(private val key: String, private val base: String, private val print: String?) {
    /** Something to tell the player. */
    class Sorry(message: String) : Exception(message)
    class Folder(val id: String, val name: String, val path: String, val devices: Set<String>)
    /** [left] bytes are still to come, in [items] files. */
    class Need(val left: Long, val items: Long)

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

    private fun ask(what: String, post: Boolean = false, wait: Int = 4000): String {
        val c = URL("$base/rest/$what").openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
        try {
            if (c is HttpsURLConnection) { c.sslSocketFactory = context(Pin(print ?: throw Sorry("Connect Syncthing again."))).socketFactory; c.setHostnameVerifier { h, _ -> h == HOST } }
            c.connectTimeout = 1500; c.readTimeout = wait; c.instanceFollowRedirects = false
            c.setRequestProperty("X-API-Key", key)
            if (post) { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close() }
            return when (val code = c.responseCode) {
                200 -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                401, 403 -> throw Sorry("Syncthing doesn't know that key.")
                else -> throw Sorry("Syncthing answered $code.")
            }
        } catch (s: Sorry) { throw s }
        catch (_: javax.net.ssl.SSLException) { throw Sorry("This isn't the Syncthing FITA was connected to. Connect it again.") }
        catch (_: Exception) { throw Sorry("Syncthing isn't running.") } finally { c.disconnect() }
    }
    private fun e(s: String) = URLEncoder.encode(s, "UTF-8")

    fun me(): String = JSONObject(ask("system/status")).getString("myID")

    fun folders(): List<Folder> = JSONArray(ask("config/folders")).let { a -> List(a.length()) { a.getJSONObject(it) } }.filter { !it.optBoolean("paused") }.map { o ->
        val d = o.optJSONArray("devices")
        Folder(o.getString("id"), o.optString("label").ifBlank { o.getString("id") }, o.optString("path"), (0 until (d?.length() ?: 0)).map { d!!.getJSONObject(it).getString("deviceID") }.toSet())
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
                if (healthy) return Syncthing(key, base, pin.seen).also { it.me() } to (base to pin.seen)
            }
            throw Sorry("Syncthing isn't running. Open it, then try again.")
        }
    }
}
