package app.mussi.fita

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import app.mussi.fita.core.OwnSync
import app.mussi.fita.core.SaveNames
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * FITA's own Syncthing: the real one, built from its source (tools/syncthing)
 * and carried in the app. It is spoken to over a socket among FITA's own
 * files, so no other app can reach it, and it doesn't get in the way of a
 * Syncthing app. Its network, and other people's Syncthings, are the same.
 */
object SyncEngine {
    private fun prefs(c: Context) = c.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    private fun binary(c: Context) = File(c.applicationInfo.nativeLibraryDir, "libsyncthing.so")
    /** This device can run it: only 64-bit ones can. */
    fun can(c: Context) = binary(c).canExecute()
    fun on(c: Context) = prefs(c).getBoolean("on", false) && can(c)
    /** Also when FITA isn't used. */
    fun always(c: Context) = prefs(c).getBoolean("always", false)
    fun always(c: Context, on: Boolean) = prefs(c).edit().putBoolean("always", on).apply()

    // Not in Android's backups: two devices with one identity can't meet.
    private fun home(c: Context) = File(c.noBackupFilesDir, "syncthing").apply { mkdirs() }
    private fun socket(c: Context) = File(home(c), "api")
    private fun key(c: Context) = prefs(c).getString("key", null) ?: ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }.also { prefs(c).edit().putString("key", it).commit() }

    // ---- Leave to reach the folders ------------------------------------------------

    fun allowed(c: Context) = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    fun allow(a: Activity) {
        if (Build.VERSION.SDK_INT < 30) return a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 0)
        runCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${a.packageName}"))) }
            .recoverCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    // ---- Talking to it -------------------------------------------------------------

    private class Own(private val at: String, private val key: String) : Syncthing.Line {
        override fun ask(what: String, method: String, body: String?, wait: Int): ByteArray {
            val all = try {
                LocalSocket().use { s ->
                    s.connect(LocalSocketAddress(at, LocalSocketAddress.Namespace.FILESYSTEM)); s.soTimeout = wait
                    s.outputStream.apply { write(OwnSync.question(method, if (what.startsWith("/")) what else "/rest/$what", key, body?.toByteArray())); flush() }
                    s.inputStream.readBytes()
                }
            } catch (_: IOException) { throw Syncthing.Sorry("Syncthing isn't running yet.") }
            val (code, answer) = OwnSync.answer(all) ?: throw Syncthing.Sorry("Syncthing didn't finish answering.")
            if (code != 200) throw Syncthing.Sorry(String(answer).trim().take(160).ifEmpty { "Syncthing answered $code." })
            return answer
        }
    }
    private fun line(c: Context): Syncthing.Line = Own(socket(c).path, key(c))
    fun ask(c: Context) = Syncthing(line(c))
    /** A picture of this device's number, for a phone to read. */
    fun picture(c: Context, number: String) = line(c).ask("/qr/?text=$number").let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }

    // ---- On and off ------------------------------------------------------------------

    /** Why it stopped by itself, until it is started again. */
    @Volatile var problem: String? = null
    /** Hears, on the main thread, who wants to connect or share something. */
    var asked: ((String) -> Unit)? = null

    fun turn(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); if (on) wake(c) else { main.removeCallbacksAndMessages(null); c.stopService(Intent(c, SyncService::class.java)) } }

    /** FITA is in front. */
    fun wake(c: Context) {
        main.removeCallbacksAndMessages(null)
        if (!on(c) || !allowed(c)) return
        runCatching { c.startForegroundService(Intent(c, SyncService::class.java)) }.onFailure { problem = "Android didn't let Syncthing start." }
    }

    /** FITA is out of sight. In a game it goes on, so the save that ends it goes out too. */
    fun rest(c: Context, playing: Boolean) {
        val a = c.applicationContext
        if (on(a) && !always(a)) main.postDelayed({ a.stopService(Intent(a, SyncService::class.java)) }, TimeUnit.MINUTES.toMillis(if (playing) 360 else 10))
    }

    // ---- The folders and devices --------------------------------------------------------

    private fun left(c: Context): Set<String> = prefs(c).getStringSet("left", emptySet())!!
    private fun left(c: Context, path: String, gone: Boolean) = prefs(c).edit().putStringSet("left", if (gone) left(c) + path else left(c) - path).apply()

    /** The save folders are synced without being asked for, except those the player took out. */
    fun mind(c: Context, paths: List<String>) {
        val s = ask(c); val have = s.folders().toMutableList()
        for (p in paths) if (p !in left(c) && OwnSync.refused(p) == null && File(p).isDirectory && have.none { SaveNames.touches(it.path, p) }) {
            val id = OwnSync.id(p, have.mapTo(HashSet()) { it.id }); val to = s.names().keys
            s.add(id, OwnSync.label(p), p, to); have += Syncthing.Folder(id, OwnSync.label(p), p, to)
        }
    }

    /** A folder the player chose. Gives back what to tell when it can't be. */
    fun take(c: Context, path: String) {
        OwnSync.refused(path)?.let { throw Syncthing.Sorry(it) }
        if (!File(path).canWrite()) throw Syncthing.Sorry("FITA can't write in that folder.")
        val s = ask(c); val have = s.folders()
        have.firstOrNull { SaveNames.touches(it.path, path) }?.let { throw Syncthing.Sorry("That is in ${it.name} already.") }
        left(c, path, false)
        s.add(OwnSync.id(path, have.mapTo(HashSet()) { it.id }), OwnSync.label(path), path, s.names().keys)
    }

    /** Another device's folder, kept in [path] here. One that was only this device's under another number becomes that one. */
    fun accept(c: Context, offer: Syncthing.Offer, path: String) {
        OwnSync.refused(path)?.let { throw Syncthing.Sorry(it) }
        if (!File(path).canWrite()) throw Syncthing.Sorry("FITA can't write in that folder.")
        val s = ask(c); val same = s.folders().filter { SaveNames.touches(it.path, path) }
        val old = same.firstOrNull { it.path.trimEnd('/') == path.trimEnd('/') }
        same.firstOrNull { it !== old }?.let { throw Syncthing.Sorry("That is in ${it.name} already. Choose another folder.") }
        if (old != null) s.drop(old)
        left(c, path, false)
        s.add(offer.id, offer.name, path, (old?.devices.orEmpty() + offer.device).toSet())
    }

    /** A device joins, and gets the save folders. */
    fun welcome(c: Context, device: String, name: String, paths: List<String>) {
        val s = ask(c); s.add(device, name)
        for (f in s.folders(paths)) if (device !in f.devices) s.share(f, device, true)
    }

    fun stop(c: Context, folder: Syncthing.Folder) { left(c, folder.path.trimEnd('/'), true); ask(c).drop(folder) }

    // ---- Running it -------------------------------------------------------------------

    /** One that an ended FITA left behind: it goes, so two never share the files. */
    internal fun clear(c: Context) { val s = ask(c); if (s.healthy()) { s.leave(); val end = System.currentTimeMillis() + 12_000; while (s.healthy() && System.currentTimeMillis() < end) Thread.sleep(200); Thread.sleep(500) } }

    internal fun log(c: Context) = File(home(c), "log.txt")
    internal fun launch(c: Context): Process = ProcessBuilder(binary(c).path, "serve").directory(home(c)).redirectErrorStream(true).redirectOutput(log(c)).apply {
        environment().putAll(mapOf("HOME" to home(c).path, "TMPDIR" to c.cacheDir.path, "STHOMEDIR" to home(c).path, "STGUIADDRESS" to "unix://${socket(c).path}", "STGUIAPIKEY" to key(c),
            "STNORESTART" to "1", "STNOUPGRADE" to "1", "STNOBROWSER" to "1", "STLOGLEVEL" to "WARN"))
    }.start()

    /** The first time: its name, and nothing sent to anyone about how it is used. Its ports are its own, so a Syncthing app keeps the usual ones. */
    internal fun settle(c: Context, s: Syncthing) {
        if (prefs(c).getInt("settled", 0) < 1) {
            s.options(JSONObject().put("listenAddresses", JSONArray(listOf("tcp://:22070", "quic://:22070", "dynamic+https://relays.syncthing.net/endpoint")))
                .put("urAccepted", -1).put("crashReportingEnabled", false).put("startBrowser", false).put("autoUpgradeIntervalH", 0))
            s.call(s.me(), Build.MODEL ?: "Android")
            prefs(c).edit().putInt("settled", 1).apply()
        }
        mind(c, Saves(c).paths())
    }

    /** It has its name and its ports. */
    fun settled(c: Context) = prefs(c).getInt("settled", 0) > 0

    internal fun tell(what: String) { main.post { asked?.invoke(what) } }
}

/** Keeps Syncthing going while a game is in front, or always. */
class SyncService : Service() {
    @Volatile private var quit = false
    @Volatile private var process: Process? = null
    private var air: WifiManager.MulticastLock? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val shown = runCatching {
            getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("sync", "Syncing", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            val n = Notification.Builder(this, "sync").setSmallIcon(R.drawable.sync).setContentTitle("FITA is syncing").setContentText("Your saves go to your other devices.").setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        }.isSuccess
        if (!shown || !SyncEngine.on(this) || !SyncEngine.allowed(this)) { stopSelf(); return START_NOT_STICKY }
        if (air == null) {
            // Without it Android keeps other devices' calls on this network from FITA.
            air = applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("fita")?.apply { setReferenceCounted(false); runCatching { acquire() } }
            kotlin.concurrent.thread(name = "fita-sync") { work() }
        }
        return if (SyncEngine.always(this)) START_STICKY else START_NOT_STICKY
    }

    private fun work() {
        var fails = 0
        // The last one may still be putting its files away.
        synchronized(turn) {
            SyncEngine.problem = null
            while (!quit) {
                val from = System.currentTimeMillis()
                runCatching {
                    SyncEngine.clear(this); if (quit) return@runCatching
                    val p = SyncEngine.launch(this); process = p
                    if (quit) end(p)
                    kotlin.concurrent.thread(isDaemon = true, name = "fita-sync-watch") { watch(p) }
                    p.waitFor()
                }.onFailure { android.util.Log.w("FITA", "Syncthing", it) }
                process = null
                if (quit) break
                fails = if (System.currentTimeMillis() - from < 60_000) fails + 1 else 1
                if (fails > 4) {
                    SyncEngine.problem = runCatching { SyncEngine.log(this).readLines().last { it.isNotBlank() }.take(200) }.getOrDefault("Syncthing couldn't start."); stopSelf(); break
                }
                Thread.sleep(1500L * fails)
            }
        }
    }

    private fun watch(p: Process) {
        val s = SyncEngine.ask(this); val told = HashSet<String>(); var ready = false
        while (p.isAlive && !quit) {
            if (!ready) { if (s.healthy()) ready = runCatching { SyncEngine.settle(this, s) }.onFailure { android.util.Log.w("FITA", "Syncthing", it) }.isSuccess }
            else runCatching {
                for ((id, name) in s.asking()) if (told.add(id)) SyncEngine.tell("$name wants to connect")
                val names = s.names()
                for (o in s.offers()) if (told.add(o.device + o.id)) SyncEngine.tell("${names[o.device] ?: "Another device"} shares ${o.name}")
            }
            Thread.sleep(if (ready) 8000 else 400)
        }
    }

    private fun end(p: Process) { runCatching { SyncEngine.ask(this).leave() }; if (!p.waitFor(8, TimeUnit.SECONDS)) p.destroy() }

    override fun onDestroy() {
        quit = true
        process?.let { p -> kotlin.concurrent.thread(name = "fita-sync-end") { end(p) } }
        runCatching { air?.release() }
        super.onDestroy()
    }

    private companion object { val turn = Any() }
}

/** The device was turned on: only for those who want it always. */
class SyncStart : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver")
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED && SyncEngine.always(c)) SyncEngine.wake(c) }
}
