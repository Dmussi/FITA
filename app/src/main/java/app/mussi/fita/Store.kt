package app.mussi.fita

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.mussi.fita.core.Apps
import app.mussi.fita.core.StoreApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** What an app's own site offers now. */
class Offer(val version: String, val apk: String?, val page: String, val sha256: String? = null)

/**
 * Apps from where their makers publish them. FITA downloads one, checks that
 * it is the app it should be and signed by the same people as the one already
 * here, and hands it to Android, which asks before it installs anything.
 */
object Store {
    /** Where one app stands. [part] is 0 to 1 while it downloads, or -1. */
    class State(val says: String, val busy: Boolean = false, val part: Float = -1f, val bad: Boolean = false)

    private val worker = Executors.newFixedThreadPool(2) { Thread(it, "fita-store").apply { priority = Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    private val states = ConcurrentHashMap<String, State>()
    private val offers = ConcurrentHashMap<String, Offer>()
    /** Main thread: something changed. */
    var onChange: (() -> Unit)? = null
    /** The activity in front, or null: Android's question is only asked over FITA. */
    var front: Activity? = null
        set(value) { field = value; if (value != null) waiting.toList().also { waiting.clear() }.forEach { it() } }
    private val waiting = ArrayList<() -> Unit>()

    fun state(app: StoreApp): State? = states[app.key]
    fun offer(app: StoreApp): Offer? = offers[app.key]
    private fun say(app: StoreApp, state: State?) { if (state == null) states.remove(app.key) else states[app.key] = state; main.post { onChange?.invoke() } }
    private fun prefs(context: Context) = context.getSharedPreferences("store", Context.MODE_PRIVATE)

    // ---- The lists ---------------------------------------------------------

    private fun mine(context: Context): List<JSONObject> = runCatching { JSONArray(prefs(context).getString("mine", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    private fun mine(context: Context, all: List<JSONObject>) = prefs(context).edit().putString("mine", JSONArray(all).toString()).apply()

    /** An address the player typed. False when it isn't one. */
    fun add(context: Context, typed: String): Boolean {
        val o = Pack.mine(typed) ?: return false
        mine(context, mine(context).filter { it.getString("url") != o.getString("url") } + o)
        return true
    }
    fun remove(context: Context, app: StoreApp) = mine(context, mine(context).filter { it.getString("url") != app.url })

    private fun kept(context: Context) = File(context.filesDir, "apps.json")

    /** The apps known now, without the internet: the last list read, or the one FITA came with. */
    fun apps(context: Context): List<StoreApp> {
        val pack = runCatching { Pack.read(kept(context).readText()) }.getOrNull()?.takeIf { it.size > 5 }
            ?: context.assets.open("apps.json").use { Pack.read(it.reader().readText()) }
        val own = Pack.read(JSONArray(mine(context)).toString()).map { a ->
            // One added by address: its package is known once it was installed.
            prefs(context).getString("is:${a.url}", null)?.let { id -> Pack.read(JSONArray().put(JSONObject().put("id", id).put("name", a.name).put("author", a.author).put("url", a.url)
                .put("overrideSource", a.source).put("categories", JSONArray(a.kinds))).toString()).first() } ?: a
        }
        // Drivers and theme files are lists' extras: nothing Android could install.
        return (own + pack).filter { !it.noDownload }.sortedBy { it.name.lowercase() }
    }

    /** Reads the pack's newest release, once a day unless [now]. */
    fun refresh(context: Context, now: Boolean, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        if (!now && System.currentTimeMillis() - prefs(app).getLong("read", 0) < DAY) return
        worker.execute {
            val ok = runCatching {
                val files = JSONObject(text("https://api.github.com/repos/${Pack.REPO}/releases/latest")).getJSONArray("assets").let { a -> List(a.length()) { a.getJSONObject(it) } }
                    .filter { it.getString("name").endsWith(".json", true) }
                val file = files.firstOrNull { Regex("""pack-v?\d""").containsMatchIn(it.getString("name")) } ?: files.first()
                val list = text(file.getString("browser_download_url"))
                check(Pack.read(list).size > 5) { "Not the list" }
                val next = File(app.filesDir, "apps.new"); next.writeText(list); check(next.renameTo(kept(app)))
                prefs(app).edit().putLong("read", System.currentTimeMillis()).apply()
            }.isSuccess
            main.post { done(ok) }
        }
    }

    // ---- The internet --------------------------------------------------------

    /** Follows redirects itself: only to https, and an app's own headers only to its own site. */
    private fun <T> open(address: String, headers: List<Pair<String, String>> = emptyList(), read: (HttpURLConnection) -> T): T {
        var at = URL(address)
        repeat(7) {
            require(at.protocol == "https") { "The address isn't secure." }
            val c = at.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 12_000; c.readTimeout = 25_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "FITA")
                if (at.host == URL(address).host) for ((k, v) in headers) c.setRequestProperty(k, v)
                val code = c.responseCode
                if (code in 300..399) at = URL(at, c.getHeaderField("Location") ?: error("The site sent FITA nowhere."))
                else { check(code == 200) { if (code == 403 || code == 429) "The site asks to try again later." else if (code == 404) "It isn't there any more." else "The site answered $code." }; return read(c) }
            } finally { c.disconnect() }
        }
        error("The site keeps sending FITA elsewhere.")
    }

    private fun InputStream.most(limit: Int): ByteArray {
        val out = ByteArrayOutputStream(); val part = ByteArray(16 * 1024)
        while (true) { val n = read(part); if (n < 0) return out.toByteArray(); out.write(part, 0, n); check(out.size() <= limit) { "The page is too big." } }
    }

    /** The page's text and where it really was. */
    private fun page(address: String, headers: List<Pair<String, String>> = emptyList()) = open(address, headers) { String(it.inputStream.most(6 shl 20)) to it.url.toString() }
    private fun text(address: String) = page(address).first
    /** A file from the internet, no bigger than [most]. */
    fun bytes(address: String, most: Int): ByteArray = open(address) { it.inputStream.most(most) }

    // ---- What is offered -------------------------------------------------------

    private fun find(app: StoreApp): Offer {
        val u = Uri.parse(app.url); val host = u.host.orEmpty().removePrefix("www."); val parts = u.pathSegments
        if (app.url == Updater.HOME) runCatching { return Updater.own(app, text(Updater.at(app) + "/version.txt")) }
        return when {
            u.path.orEmpty().endsWith(".apk", true) -> Offer(parts.last(), app.url, app.url)
            host == "github.com" -> releases(app, "https://api.github.com/repos/${parts[0]}/${parts[1]}/releases?per_page=20")
            app.source.lowercase() in setOf("codeberg", "forgejo", "gitea") || host == "codeberg.org" -> releases(app, "https://$host/api/v1/repos/${parts[0]}/${parts[1]}/releases?limit=20")
            host == "f-droid.org" || host == "apt.izzysoft.de" -> {
                val base = if (host == "f-droid.org") "https://f-droid.org" else "https://apt.izzysoft.de/fdroid"
                val o = JSONObject(text("$base/api/v1/packages/${app.id}")); val code = o.getLong("suggestedVersionCode")
                val all = o.getJSONArray("packages")
                Offer((0 until all.length()).map(all::getJSONObject).firstOrNull { it.getLong("versionCode") == code }?.optString("versionName") ?: "$code", "$base/repo/${app.id}_$code.apk", app.url)
            }
            else -> site(app)
        }
    }

    private fun releases(app: StoreApp, api: String): Offer {
        val all = JSONArray(text(api))
        for (i in 0 until all.length()) {
            val r = all.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease") && !app.previews) continue
            if (app.titleFilter.isNotBlank() && !Regex(app.titleFilter).containsMatchIn(r.optString("name"))) continue
            val files = r.optJSONArray("assets")?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty()
            val apk = Apps.pick(files.map { it.getString("name") to it.getString("browser_download_url") }, app, Build.SUPPORTED_ABIS.toList()) ?: continue
            val tag = r.optString("tag_name")
            val base = if (app.dateIsVersion) r.optString("published_at").take(10) else if (app.titleIsVersion) r.optString("name").ifBlank { tag } else tag
            val sum = files.firstOrNull { it.optString("browser_download_url") == apk }?.optString("digest").orEmpty()
            return Offer(Apps.version(app, base) ?: base, apk, r.optString("html_url").ifBlank { app.url }, sum.removePrefix("sha256:").takeIf { sum.startsWith("sha256:") })
        }
        error("It has no release for this device.")
    }

    private fun site(app: StoreApp): Offer {
        var (body, at) = page(app.url, app.headers)
        for (s in app.steps) {
            val on = Apps.links(body, slash(at), app.anyLink).filter { Regex(s.filter).containsMatchIn(if (s.byText) it.second else it.first) }.map { it.first }
            page(Apps.sorted(on, s.byName, s.reverse, s.asIs).lastOrNull() ?: error("Its site has changed."), app.headers).let { body = it.first; at = it.second }
        }
        val wanted = Regex(app.linkFilter.ifBlank { """\.apk(\?|$)""" })
        fun on(any: Boolean) = Apps.links(body, slash(at), any).map { it.first }.filter { wanted.containsMatchIn(it) }
            .filter { app.apkFilter.isBlank() || Regex(app.apkFilter).containsMatchIn(it) != app.apkFilterOut }
        val apk = Apps.sorted(on(app.anyLink).ifEmpty { on(true) }, app.byName, app.reverse, app.asIs).lastOrNull() ?: error("Its site has no download FITA can find.")
        return Offer(Apps.version(app, if (app.versionFromPage) body else apk) ?: apk.substringAfterLast('/').removeSuffix(".apk"), apk, at)
    }
    /** A folder's own links start inside it, also when its address lost the slash. */
    private fun slash(at: String) = if ('.' in at.substringAfterLast('/') || '?' in at || at.endsWith("/")) at else "$at/"

    // ---- This device ---------------------------------------------------------

    fun here(context: Context, id: String): PackageInfo? = if (id.isBlank()) null else runCatching { context.packageManager.getPackageInfo(id, 0) }.getOrNull()

    /** There is a newer one than the one here. */
    fun behind(context: Context, app: StoreApp): Boolean {
        val it = here(context, app.id) ?: return false; val offer = offers[app.key] ?: return false
        // Installed by FITA and untouched since: another release is a newer one.
        val from = prefs(context).getString("from:${app.key}", null)?.split('|', limit = 2)
        if (from != null && from[0] == it.longVersionCode.toString()) return from[1] != offer.version
        return Apps.newer(offer.version, it.versionName.orEmpty())
    }

    /** Looks at the sites of the apps installed here. [done] gets how many are behind. */
    fun check(context: Context, apps: List<StoreApp>, now: Boolean, done: (Int) -> Unit) {
        val app = context.applicationContext
        if (!now && System.currentTimeMillis() - prefs(app).getLong("checked", 0) < DAY / 2) return
        prefs(app).edit().putLong("checked", System.currentTimeMillis()).apply()
        val mine = apps.filter { here(app, it.id) != null }
        worker.execute {
            for (a in mine) { runCatching { find(a) }.onSuccess { offers[a.key] = it }; main.post { onChange?.invoke() } }
            main.post { done(mine.count { behind(app, it) }) }
        }
    }

    /** One app's site, asked once a day unless [now]. [found] hears a newer version, or null. */
    fun look(context: Context, app: StoreApp, now: Boolean, failed: (String) -> Unit = {}, found: (String?) -> Unit) {
        val c = context.applicationContext
        if (!now && System.currentTimeMillis() - prefs(c).getLong("looked:${app.id}", 0) < DAY) return
        worker.execute {
            val offer = runCatching { find(app) }.getOrElse { e -> val why = if (e is IllegalStateException) e.message else null; main.post { failed(why ?: "Is there internet?") }; return@execute }
            offers[app.key] = offer; prefs(c).edit().putLong("looked:${app.id}", System.currentTimeMillis()).apply()
            val newer = if (behind(c, app)) offer.version else null
            main.post { found(newer) }
        }
    }

    // ---- Getting one -----------------------------------------------------------

    /** Finds, downloads and installs [app], or says it is up to date. */
    fun get(context: Context, app: StoreApp, again: Boolean = false) {
        if (states[app.key]?.busy == true) return
        val c = context.applicationContext
        say(app, State("Looking…", true))
        worker.execute {
            var file: File? = null
            try {
                val offer = find(app).also { offers[app.key] = it }
                if (!again && here(c, app.id) != null && !behind(c, app)) { say(app, State("Up to date")); return@execute }
                file = download(c, offer) { part -> say(app, State(if (part < 0) "Downloading…" else "Downloading ${(part * 100).toInt()}%", true, part)) }
                val info = verify(c, app, file)
                val ready = file
                say(app, State("Android will ask you to confirm", true))
                main.post {
                    val go = { front?.let { install(it, app, offer, ready, info) } ?: Unit }
                    if (front != null) go() else { say(app, State("Ready: come back to install it", true)); waiting += go }
                }
            } catch (e: Exception) {
                file?.delete()
                say(app, State(when (e) { is java.net.UnknownHostException -> "No internet."; is java.net.SocketTimeoutException -> "The site didn't answer."; else -> e.message ?: "It didn't work." }, bad = true))
            }
        }
    }

    fun download(context: Context, offer: Offer, tell: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "apps").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > DAY }?.forEach { it.delete() }
        val file = File.createTempFile("get", ".apk", dir)
        try {
            open(offer.apk ?: error("It has no download.")) { c ->
                val all = c.contentLengthLong
                if (all > 0) check(dir.usableSpace > all * 2) { "There isn't enough room: it needs ${all * 2 shr 20} MB." }
                val sum = MessageDigest.getInstance("SHA-256")
                c.inputStream.use { from -> file.outputStream().use { to ->
                    val part = ByteArray(64 * 1024); var got = 0L; var told = 0L
                    while (true) {
                        val n = from.read(part); if (n < 0) break
                        to.write(part, 0, n); sum.update(part, 0, n); got += n
                        if (got - told > 400_000) { told = got; tell(if (all > 0) got / all.toFloat() else -1f) }
                    }
                    check(all < 0 || got == all) { "The download broke off." }
                } }
                val made = sum.digest().joinToString("") { "%02x".format(it) }
                check(offer.sha256 == null || offer.sha256.equals(made, true)) { "The download was damaged." }
            }
            return file
        } catch (e: Exception) { file.delete(); throw e }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo) = info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }?.toSet().orEmpty()

    /** The right app, whole, no older, and from the same maker as the one here. */
    fun verify(context: Context, app: StoreApp, file: File): PackageInfo {
        val pm = context.packageManager; val flag = PackageManager.GET_SIGNING_CERTIFICATES
        val info = pm.getPackageArchiveInfo(file.path, flag) ?: error("The download isn't an app.")
        check(app.id.isBlank() || app.otherId || info.packageName == app.id) { "It's another app: ${info.packageName}." }
        val old = runCatching { pm.getPackageInfo(info.packageName, flag) }.getOrNull() ?: return info
        check(info.longVersionCode >= old.longVersionCode) { "The one you have is newer." }
        check(signers(info).any { it in signers(old) }) { "The one you have was signed by someone else. Uninstall it first. That deletes its settings and may delete its saves." }
        return info
    }

    fun install(activity: Activity, app: StoreApp, offer: Offer, file: File, info: PackageInfo) {
        val c = activity.applicationContext
        worker.execute {
            try {
                val installer = c.packageManager.packageInstaller
                val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(info.packageName); setSize(file.length()) })
                val action = "${c.packageName}.INSTALLED.$id"
                val hears = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, i: Intent) {
                        when (val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                                say(app, State("Android will ask you to confirm", true))
                                val over = front
                                if (ask == null || over == null || runCatching { over.startActivity(ask) }.isFailure) {
                                    runCatching { installer.abandonSession(id) }; runCatching { c.unregisterReceiver(this) }; file.delete()
                                    say(app, State("Android didn't open its installer. Try again.", bad = true))
                                }
                            }
                            else -> {
                                runCatching { c.unregisterReceiver(this) }; file.delete()
                                if (status == PackageInstaller.STATUS_SUCCESS) {
                                    prefs(c).edit().putString("from:${app.key}", "${info.longVersionCode}|${offer.version}").putString("is:${app.url}", info.packageName).apply()
                                    say(app, State("Installed"))
                                } else say(app, State(when (status) {
                                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Not installed."
                                    PackageInstaller.STATUS_FAILURE_STORAGE -> "There isn't enough room."
                                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "It doesn't run on this device."
                                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "It clashes with the one you have."
                                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked it."
                                    else -> "Android couldn't install it."
                                }, bad = status != PackageInstaller.STATUS_FAILURE_ABORTED))
                            }
                        }
                    }
                }
                val filter = IntentFilter(action)
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(hears, filter, Context.RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") c.registerReceiver(hears, filter)
                installer.openSession(id).use { s ->
                    s.openWrite("app", 0, file.length()).use { to -> file.inputStream().use { it.copyTo(to, 256 * 1024) }; s.fsync(to) }
                    // Android fills in its answer, so the intent has to be open to change; it is for FITA only.
                    val back = PendingIntent.getBroadcast(c, id, Intent(action).setPackage(c.packageName), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(back.intentSender)
                }
            } catch (e: Exception) { file.delete(); say(app, State("Android didn't take it: ${e.message}", bad = true)) }
        }
    }

    const val DAY = 86_400_000L
}

/** FITA's own newer versions, from its releases on GitHub. */
object Updater {
    const val HOME = "https://github.com/Dmussi/FITA"
    fun at(app: StoreApp) = HOME + if (app.previews) "/releases/download/next" else "/releases/latest/download"

    /** What a release says of itself: its version and its file's checksum. GitHub counts how often its lists are asked for, but not this. */
    fun own(app: StoreApp, says: String): Offer {
        val (v, sum) = Regex("""^([0-9][0-9.]*(?:-preview\.[0-9]+)?) ([0-9a-f]{64})\s*$""").find(says)!!.destructured
        check(app.previews == "-preview." in v)
        return if (app.previews) Offer(v, at(app) + "/FITA-next.apk", "$HOME/releases/tag/next", sum) else Offer("v$v", "$HOME/releases/download/v$v/FITA.apk", "$HOME/releases/tag/v$v", sum)
    }

    /** FITA as an app of the store: Android's question and all the checks are the same. */
    fun self(context: Context): StoreApp {
        // A preview follows the previews, a release the releases.
        val preview = context.packageName.endsWith(".next")
        return StoreApp(context.packageName, "FITA", "Dmussi", HOME, "GitHub", emptyList(), "",
            apkFilter = if (preview) "^FITA-next\\.apk$" else "^FITA\\.apk$", previews = preview, titleIsVersion = preview, versionPattern = if (preview) """[0-9][0-9.]*-preview\.[0-9]+""" else "")
    }

    /** Asks once a day unless [now]. [found] hears the newer version, or null. */
    fun look(context: Context, now: Boolean, failed: (String) -> Unit = {}, found: (String?) -> Unit) = Store.look(context, self(context), now, failed) { v ->
        prefs(context).edit().putString("version", v).putString("over", mine(context)).apply(); found(v)
    }

    /** The newer version found last, until it's installed: Cappy holds her sign up for as long as that. */
    fun waiting(context: Context): String? = prefs(context).run { if (getString("over", null) == mine(context)) getString("version", null) else null }

    private fun prefs(context: Context) = context.getSharedPreferences("new", Context.MODE_PRIVATE)
    private fun mine(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).versionName
}
