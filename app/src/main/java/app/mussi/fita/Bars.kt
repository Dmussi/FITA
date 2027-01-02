package app.mussi.fita

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.mussi.fita.core.Mirror
import app.mussi.fita.core.Slang
import org.json.JSONObject
import java.io.File

/**
 * "Fill the Black Bars": puts FITA's shader in RetroArch's config folder and
 * turns it on for the cores that draw flat pictures (core/Mirror.kt). What was
 * there is kept in FITA and comes back when it's turned off.
 */
class Bars(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("bars", Context.MODE_PRIVATE)
    private val kept = File(this.context.filesDir, "bars.json")
    private val files get() = context.contentResolver

    val on get() = prefs.getBoolean("on", false)
    var light: Mirror.Light get() = Mirror.Light.entries[prefs.getInt("light", 1).coerceIn(0, 3)]; set(v) = prefs.edit().putInt("light", v.ordinal).apply()
    var line: Mirror.Line get() = Mirror.Line.entries[prefs.getInt("line", 1).coerceIn(0, 2)]; set(v) = prefs.edit().putInt("line", v.ordinal).apply()
    var place: Mirror.Place get() = Mirror.Place.entries[prefs.getInt("place", 0).coerceIn(0, 2)]; set(v) = prefs.edit().putInt("place", v.ordinal).apply()
    /** Whole times the game's own size, and never a part of it. */
    var whole: Boolean get() = prefs.getBoolean("whole", false); set(v) = prefs.edit().putBoolean("whole", v).apply()
    // Before there were looks, "grid" was one switch for every system: 0 off, 1 soft, 2 strong.
    var strength: Mirror.Strength get() = Mirror.Strength.entries[prefs.getInt("strength", if (prefs.getInt("grid", 0) == 0) 1 else prefs.getInt("grid", 0).coerceIn(1, 2) * 2 - 2)]; set(v) = prefs.edit().putInt("strength", v.ordinal).apply()
    /** The name of one of FITA's looks, or the paths of RetroArch's shaders in their order with | between them, and at the end a look on top if there is one. */
    fun look(system: String): String = prefs.getString("look.$system", null) ?: prefs.getString("look.${sys(system)}", null) ?: if (prefs.getInt("grid", 0) > 0) Mirror.Look.GRID.name else Mirror.Look.NONE.name
    fun look(systems: Collection<String>, look: String) = prefs.edit().apply { for (s in systems) putString("look.$s", look) }.apply()
    private fun simple(look: String) = Mirror.Look.entries.firstOrNull { it.name == bare(look) }

    // Where a system is asked for, one game of it can stand: "gba@its id".
    private fun sys(who: String) = who.substringBefore('@')
    fun mine(g: Game) = "${g.system.id}@${g.id}"
    /** The game when it has a look of its own, else its system. */
    fun who(g: Game): String = mine(g).let { if (prefs.contains("look.$it")) it else g.system.id }
    /** The game looks like all of its system again. */
    fun same(g: Game) = prefs.edit().remove("look.${mine(g)}").apply()

    // A look the player made is another one with settings that go with it to every system: "DOTS#3".
    private fun number(look: String) = look.substringAfter('#', "").toIntOrNull()
    fun bare(look: String) = look.substringBefore('#')
    val yours: List<String> get() = prefs.getString("yours", "").orEmpty().split('\n').filter { number(it) != null }
    fun keep(look: String, values: Map<String, String>): String {
        val all = yours; val next = bare(look) + "#" + ((all.mapNotNull(::number).maxOrNull() ?: 0) + 1)
        prefs.edit().putString("yours", (all + next).joinToString("\n")).apply(); tune("", next, values); return next
    }
    fun forget(look: String) = prefs.edit().putString("yours", (yours - look).joinToString("\n")).remove("yours.${number(look)}").apply()

    fun stack(look: String): List<String> = bare(look).split('|').filter { it.endsWith(".slangp") }
    fun top(look: String): Mirror.Look = simple(look.substringAfterLast('|')) ?: Mirror.Look.NONE
    fun look(shaders: List<String>, top: Mirror.Look): String = if (shaders.isEmpty()) top.name else (shaders + listOfNotNull(top.name.takeIf { top != Mirror.Look.NONE })).joinToString("|")
    fun label(look: String): String = number(look)?.takeIf { look in yours }?.let { "Yours $it" } ?: simple(look)?.label ?: stack(look).let { s -> val more = s.size - 1 + if (top(look) == Mirror.Look.NONE) 0 else 1; Slang.name(s.first()) + if (more > 0) " + $more" else "" }
    /** RetroArch's shaders that were tried with FITA's. */
    val shaders: List<String> by lazy { this.context.assets.open("shaders.txt").use { it.reader().readLines() }.filter { it.isNotEmpty() } }
    /** The video driver for systems with RetroArch's own shaders. FITA's looks work with any. */
    var driver: Mirror.Driver get() = prefs.getInt("driver", -1).let { Mirror.Driver.entries.getOrNull(it) } ?: if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)) Mirror.Driver.VULKAN else Mirror.Driver.GLCORE; set(v) = prefs.edit().putInt("driver", v.ordinal).apply()
    val recent: List<String> get() = prefs.getString("recent", "").orEmpty().split('\n').filter { it in shaders }
    private val tree: Uri? get() = prefs.getString("tree", null)?.let(Uri::parse)
    /** True when FITA goes to the folder itself, without one that was chosen. */
    val direct get() = prefs.getString("config", null)?.startsWith("/") == true
    val ready get() = tree != null || direct
    /** FITA's own player reads RetroArch's folder too. Without RetroArch's app nobody has to choose it: with Android's leave FITA goes there itself. */
    fun own() = prefs.edit().putString("config", Player.config(context)).remove("tree").apply()
    fun uses(folder: Uri) = folder == tree

    /** Google Play's RetroArch may not read a folder that others write in. */
    fun blind(): Boolean = Emulators.retroArch(context)?.let { pkg ->
        val asks = runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList() }.getOrNull() ?: return false
        "android.permission.READ_EXTERNAL_STORAGE" !in asks && "android.permission.MANAGE_EXTERNAL_STORAGE" !in asks
    } ?: false

    // ---- Files -----------------------------------------------------------------

    // An id is Android's for a document, or a path for what FITA reaches itself.
    private class Doc(val id: String, val folder: Boolean)
    private fun list(dir: String): Map<String, Doc> {
        if (dir.startsWith("/")) return (File(dir).apply { mkdirs() }.listFiles() ?: error("FITA can't reach RetroArch's folder. Android has to allow it to reach your files.")).associate { it.name to Doc(it.path, it.isDirectory) }
        val all = HashMap<String, Doc>()
        (files.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null)
            ?: error("RetroArch's folder can't be read. Choose it again.")).use { q ->
            while (q.moveToNext()) all[q.getString(1) ?: continue] = Doc(q.getString(0) ?: continue, q.getString(2) == Document.MIME_TYPE_DIR)
        }
        return all
    }
    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun make(dir: String, type: String, name: String): String = if (dir.startsWith("/")) File(dir, name).also { if (type == Document.MIME_TYPE_DIR) check(it.isDirectory || it.mkdirs()) { "$name couldn't be made." } }.path else
        DocumentsContract.getDocumentId(DocumentsContract.createDocument(files, uri(dir), type, name) ?: error("$name couldn't be made."))
    private fun folder(dir: String, name: String, there: Map<String, Doc>) = there[name]?.also { check(it.folder) { "$name isn't a folder." } }?.id ?: make(dir, Document.MIME_TYPE_DIR, name)
    private fun read(d: Doc) = if (d.id.startsWith("/")) File(d.id).readText() else (files.openInputStream(uri(d.id)) ?: error("A file can't be read.")).use { it.readBytes().toString(Charsets.UTF_8) }
    private fun write(dir: String, name: String, text: String, there: Map<String, Doc>) { if (there[name]?.let(::read) != text) write(dir, name, text.toByteArray(), there) }
    private fun write(dir: String, name: String, bytes: ByteArray, there: Map<String, Doc>) = if (dir.startsWith("/")) File(dir, name).writeBytes(bytes) else
        (files.openOutputStream(uri(there[name]?.id ?: make(dir, "application/octet-stream", name)), "wt") ?: error("$name can't be written.")).use { it.write(bytes) }
    private fun drop(d: Doc) { if (d.id.startsWith("/")) File(d.id).deleteRecursively() else DocumentsContract.deleteDocument(files, uri(d.id)) }

    /** The player's choice: RetroArch's folder, or the config folder in it. Else why not. */
    fun choose(chosen: Uri): String? {
        val was = prefs.getString("tree", null)
        prefs.edit().putString("tree", chosen.toString()).apply()
        val top = DocumentsContract.getTreeDocumentId(chosen); val name = top.substringAfterLast('/').substringAfterLast(':')
        val config = runCatching { when {
            name.equals("config", true) -> top
            name.equals("RetroArch", true) -> folder(top, "config", list(top))
            else -> list(top).let { l -> if (l["config"]?.folder == true && ("saves" in l || "states" in l || "system" in l)) l.getValue("config").id else null }
        } }.getOrNull()
        prefs.edit().apply { if (config == null) putString("tree", was) else putString("config", config) }.apply()
        return if (config == null) "That isn't RetroArch's folder. It's called RetroArch, and it's usually in the device's own storage." else null
    }

    // ---- On and off --------------------------------------------------------------

    private fun book() = runCatching { JSONObject(kept.readText()) }.getOrDefault(JSONObject())
    private fun keep(o: JSONObject) { val next = File(kept.path + ".new"); next.writeText(o.toString()); check(next.renameTo(kept)) { "FITA has no room to keep your settings." } }

    @Suppress("DEPRECATION") private fun version() = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
    private fun shader(config: String, top: Map<String, Doc>) {
        val home = folder(config, Mirror.HOME, top); val inside = list(home)
        for (f in Mirror.files) write(home, f, context.assets.open("mirror/$f").use { it.readBytes().toString(Charsets.UTF_8) }, inside)
        prefs.edit().putInt("made", version()).apply()
    }
    /** Not on the main thread. A newer FITA can have a better shader. The cores' presets stay as they are. */
    fun renew() {
        if (!on || prefs.getInt("made", 0) == version()) return
        val config = prefs.getString("config", null) ?: return
        val top = list(config); shader(config, top)
        // The settings the shader needs can be more than before.
        for (core in Mirror.cores.keys) top[core]?.let { d -> tune(core, prefs.getString("worn.$core", null) ?: Mirror.mainOf(core).id, d.id, list(d.id)) }
        // Looks from before FITA noted who wears what.
        if (prefs.all.keys.any { it.startsWith("look.") } && Mirror.cores.keys.none { prefs.contains("mark.$it") }) turnOn()
    }

    // ---- RetroArch's own shaders ---------------------------------------------------

    private val web = File(this.context.filesDir, "slang/${Slang.VERSION.take(8)}")
    /** The ones in the RetroArch that is here. */
    @Suppress("DEPRECATION") private val own get() = File(context.filesDir, "slang/own" + (Emulators.retroArch(context)?.let { runCatching { context.packageManager.getPackageInfo(it, 0).versionCode }.getOrNull() } ?: 0))
    private fun home(path: String): File = own.let { if (File(it, path).isFile) it else web }
    /**
     * RetroArch keeps its shaders where no other app may look, but it unpacked them from its
     * own app file, which can be read. False when that has no such shader, or not all of it.
     */
    private fun unpack(path: String): Boolean {
        val app = Emulators.retroArch(context) ?: return false
        return java.util.zip.ZipFile(context.packageManager.getApplicationInfo(app, 0).sourceDir).use { zip ->
            val at = zip.entries().asSequence().map { it.name }.firstOrNull { "/shaders_slang/" in it }?.let { it.substringBefore("/shaders_slang/") + "/shaders_slang/" } ?: return false
            val all = LinkedHashMap<String, ByteArray>(); var next = listOf(path)
            while (next.isNotEmpty()) next = next.filter { it !in all }.flatMap { p ->
                val b = zip.getInputStream(zip.getEntry(at + p) ?: return false).use { it.readBytes() }; all[p] = b; Slang.needs(p, b)
            }
            // The preset last: where it is, all of it is.
            val to = own
            for ((p, b) in all.entries.reversed()) { val f = File(to, p); f.parentFile!!.mkdirs(); val part = File.createTempFile("part", null, f.parentFile); part.writeBytes(b); check(part.renameTo(f)) { "FITA has no room for this shader." } }
            true
        }
    }
    /** Gets [path] and all it's made of, from RetroArch or else from the internet, unless it's here. Not on the main thread. */
    fun fetch(path: String, say: (String) -> Unit = {}) {
        if (home(path) != web || runCatching { unpack(path) }.getOrDefault(false)) return
        val cache = web
        val seen = LinkedHashSet<String>(); var next = listOf(path)
        val hands = java.util.concurrent.Executors.newFixedThreadPool(6)
        try {
            while (next.isNotEmpty()) {
                val got = next.filter(seen::add).map { p -> hands.submit(java.util.concurrent.Callable {
                    val f = File(cache, p)
                    if (!f.isFile) {
                        val b = Store.bytes(Slang.address(p), 48 shl 20); f.parentFile!!.mkdirs()
                        val part = File.createTempFile("part", null, f.parentFile); part.writeBytes(b); check(part.renameTo(f)) { "FITA has no room for this shader." }
                    }
                    Slang.needs(p, f.readBytes())
                }) }
                next = got.flatMap { try { it.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e } }.distinct().filter { it !in seen }
                if (next.isNotEmpty()) say("${seen.size} files, ${next.size} more")
            }
        } finally { hands.shutdownNow() }
    }
    /** Where a fetched shader is. FITA's own player reads it there. */
    fun file(path: String) = File(home(path), path)
    /** Tried last, first in the lists. */
    fun tried(path: String) = prefs.edit().putString("recent", (listOf(path) + recent.filter { it != path }).take(6).joinToString("\n")).apply()
    /** Puts a shader that was fetched in RetroArch's folder, once while FITA runs. */
    private fun place(path: String) = synchronized(placed) { put(path) }
    private fun put(path: String) {
        if (path in placed) return
        val config = prefs.getString("config", null) ?: return
        val cache = home(path); val from = if (cache == web) "web" else cache.name
        class Dir(val id: String, val there: Map<String, Doc>)
        val dirs = HashMap<String, Dir>()
        fun dir(p: String): Dir = dirs.getOrPut(p) {
            if (p.isEmpty()) folder(config, Mirror.HOME, list(config)).let { h -> folder(h, Mirror.SHADERS, list(h)) }.let { s -> folder(s, from, list(s)) }.let { Dir(it, list(it)) }
            else { val up = dir(p.substringBeforeLast('/', "")); val id = folder(up.id, p.substringAfterLast('/'), up.there); Dir(id, list(id)) }
        }
        val seen = LinkedHashSet<String>(); var next = listOf(path)
        while (next.isNotEmpty()) next = next.filter(seen::add).flatMap { Slang.needs(it, File(cache, it).readBytes()) }.filter { it !in seen }
        // Presets are only read by FITA.
        val done = prefs.getStringSet("placed", null).orEmpty(); val now = HashSet(done)
        for (p in seen) if (!p.endsWith(".slangp")) {
            val d = dir(p.substringBeforeLast('/', "")); val name = p.substringAfterLast('/')
            val mark = "${cache.name}/$p"
            if (name !in d.there || mark !in done) { write(d.id, name, File(cache, p).readBytes(), d.there); now += mark }
        }
        prefs.edit().putStringSet("placed", now).apply(); placed += path
    }

    // ---- Who looks how -----------------------------------------------------------

    /** The screen games are on, as the shelf measured it. Asked beside a game, Android gives the other screen's size for it. */
    private val room: Pair<Int, Int> get() = seen ?: (context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY).mode
        .let { maxOf(it.physicalWidth, it.physicalHeight) to minOf(it.physicalWidth, it.physicalHeight) }
    /** Changes when a core's preset has to be written again. */
    private fun mark(system: String) = look(system).let { l -> "$light $line $place $whole $l " + (if (top(l) != Mirror.Look.NONE) "$strength " else "") + if (simple(l) != null) "" else "$room ${Slang.VERSION} $driver" } + tuned(system).let { if (it.isEmpty()) "" else " $it" }
    private fun preset(core: String, kind: String, system: String) = Mirror.tuned(plainly(core, kind, system), tuned(system))
    private fun plainly(core: String, kind: String, system: String, l: String = look(system)): String {
        // The gl driver can't use these: there only the look is left.
        if (simple(l) != null || kind != "slangp") return Mirror.preset(core, kind, light, line, place, whole, top(l), strength)
        val (w, h) = room
        return Mirror.preset(core, light, line, place, whole, top(l), strength, stack(l).map { p -> val cache = home(p); Triple(p, Slang.flat(p, { File(cache, it).readText() }), if (cache == web) "web" else cache.name) }, Slang.size(w, h, Mirror.shape(sys(system)), if (whole) Mirror.lines(sys(system)) else 0))
    }

    // ---- The player's own settings of a shader --------------------------------------

    /** What was moved, for a system's games with this look: each look keeps its own. */
    fun tuned(system: String, look: String = look(system)): Map<String, String> =
        prefs.getString(tuning(system, look), null).orEmpty().split(';').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
    private fun tuning(system: String, look: String) = number(look)?.let { "yours.$it" } ?: "tune.$system.$look"
    fun tune(system: String, look: String, values: Map<String, String>) = prefs.edit().apply { if (values.isEmpty()) remove(tuning(system, look)) else putString(tuning(system, look), values.entries.joinToString(";") { "${it.key}=${it.value}" }) }.apply()
    /** Not on the main thread. All that can be moved in [look]: first FITA's part when the bars are filled, then each shader's own. */
    fun knobs(look: String, filled: Boolean): List<Slang.Knob> {
        val all = LinkedHashMap<String, Slang.Knob>()
        if (filled || plain(look)) for (k in Mirror.knobs(top(look), strength)) all[k.id] = k
        for (p in stack(look)) {
            fetch(p); val cache = home(p); val seen = LinkedHashSet<String>(); var next = listOf(p)
            while (next.isNotEmpty()) next = next.filter(seen::add).flatMap { f -> Slang.needs(f, File(cache, f).readBytes()) }.filter { it !in seen }
            for (f in seen) if (f.substringAfterLast('.').lowercase() in setOf("slang", "inc", "h")) for (k in Slang.knobs(File(cache, f).readText())) all.putIfAbsent(k.id, k)
            // A preset can begin somewhere else than its shaders do.
            for ((id, v) in Slang.flat(p, { File(cache, it).readText() })) { val k = all[id] ?: continue; v.toFloatOrNull()?.let { all[id] = k.at(it) } }
        }
        return all.values.toList()
    }
    /** Not on the main thread. The preset FITA's player draws [path] with where the bars stay black: the shader's own, or one with what was moved. */
    fun drawn(system: String, path: String): File {
        val own = file(bare(path)); val values = tuned(system, path); if (!plain(path) && (values.isEmpty() || !own.isFile)) return own
        return alone(path, values, sys(system))
    }
    private fun alone(look: String, values: Map<String, String>, name: String): File {
        val l = simple(look); val kind = if (l != null && gl) "glslp" else "slangp"; val dir = File(context.filesDir, "slang/tuned").apply { mkdirs() }
        if (l != null) for (f in Mirror.files) File(dir, f).writeBytes(context.assets.open("mirror/$f").use { it.readBytes() })
        return File(dir, "$name.$kind").apply { writeText(Mirror.tuned(if (l != null) Mirror.alone("$dir/fita-mirror.$kind", l, strength) else "#reference \"${file(bare(look)).path}\"\n", values)) }
    }
    /** The game that is on is drawn with "gl", which can't do RetroArch's shaders. */
    val gl: Boolean get() = context.getSharedPreferences("player", Context.MODE_PRIVATE).getString("driver", null) == "gl"

    // ---- Only to see it, beside a game ----------------------------------------------

    private fun folder(): String { val config = checkNotNull(prefs.getString("config", null)); return checkNotNull(if (config.startsWith("/")) config else Library.pathOf(tree!!, config)) { "You'll see it the next time you start a game." } }
    /** Not on the main thread. A preset with [look] as it would be, and nothing of the player's changes. */
    fun tryout(core: String?, system: String, look: String, values: Map<String, String>, say: (String) -> Unit): File {
        for (p in stack(look)) { fetch(p, say); if (fills(core)) place(p) }
        if (!fills(core)) return alone(look, values, "try")
        val kind = if (gl) "glslp" else "slangp"; val dir = File(context.filesDir, "slang/tuned").apply { mkdirs() }
        return File(dir, "try.$kind").apply { writeText(Mirror.tuned(plainly(Mirror.folder(core!!)!!, kind, system, look), values).replace("\"../${Mirror.HOME}/", "\"${folder()}/${Mirror.HOME}/")) }
    }
    /** What the game is drawn with when nothing is tried. */
    fun real(core: String?, system: String, look: String): String =
        if (fills(core)) Mirror.folder(core!!)!!.let { "${folder()}/$it/$it.${if (gl) "glslp" else "slangp"}" } else if (look.isEmpty()) "" else drawn(system, look).path
    /** How FITA's shader is set for [core]'s games, without a look. */
    fun around(core: String?): Map<String, Float> = if (fills(core)) Mirror.values(Mirror.folder(core!!)!!, light, line, place, whole) else mapOf("FM_LINE" to 0f, "FM_LIGHT" to 0f, "FM_SHAPE" to 3f)
    /** The screen games are on, until the game says itself. */
    val screen: Pair<Int, Int> get() = room

    /** The core's own settings, from what they were without FITA. */
    private fun tune(core: String, system: String, dir: String, there: Map<String, Doc>) {
        val old = book().optJSONObject(core)?.let { if (it.isNull("cfg")) null else it.getString("cfg") }
        write(dir, "$core.cfg", Mirror.with(there["$core.cfg"]?.let(::read)?.let { Mirror.without(it, old) }, if (simple(look(system)) != null) Mirror.Driver.OWN else driver), there)
    }
    private fun wear(core: String, system: String, dir: String, there: Map<String, Doc>) {
        val l = look(system); for (p in stack(l)) { fetch(p); place(p) }
        val mark = mark(system); val texts = Mirror.kinds.associateWith { preset(core, it, system) }
        for ((k, t) in texts) write(dir, "$core.$k", t, there)
        tune(core, system, dir, there)
        prefs.edit().putString("worn.$core", system).putString("mark.$core", mark).apply { for ((k, t) in texts) putString("text.$core.$k", t) }.apply()
    }
    /** Not on the main thread. RetroArch's shaders were chosen: get them, and see that they go together, before anything changes. */
    fun choose(systems: Collection<String>, look: String, say: (String) -> Unit) {
        val paths = stack(look)
        for (p in paths) fetch(p, say)
        Slang.clash(paths) { p, f -> File(home(p), f).readBytes() }?.let { error(it) }
        Slang.before(paths.map { p -> val cache = home(p); Slang.Part(p, Slang.flat(p, { File(cache, it).readText() }), "") }, 640 to 480, "", emptyList())
        paths.lastOrNull { it !in recent }?.let { p -> prefs.edit().putString("recent", (listOf(p) + recent).take(6).joinToString("\n")).apply() }
        say("Putting it in RetroArch…"); for (p in paths) place(p)
        look(systems, look); restyle(systems)
    }
    /** Not on the main thread. After the look of [systems] changed. */
    fun restyle(systems: Collection<String>) {
        val config = prefs.getString("config", null) ?: error("Choose RetroArch's folder first.")
        val top = list(config)
        for (core in systems.mapNotNull { app.mussi.fita.core.Systems[sys(it)] }.flatMap(Mirror::foldersOf).distinct()) {
            val asked = systems.map(::sys); val users = Mirror.systems.filter { core in Mirror.foldersOf(it) }.map { it.id }.filter { it in asked }
            val worn = prefs.getString("worn.$core", null) ?: Mirror.mainOf(core).id.takeIf { it in users } ?: users.first()
            val dir = top[core]?.id ?: continue
            if (sys(worn) in users) wear(core, worn, dir, list(dir))
        }
    }
    /** One core can play several systems. True when it already has the look of [system]. */
    fun worn(core: String, system: String): Boolean {
        val folder = Mirror.folder(core) ?: return true
        return !on || prefs.getString("mark.$folder", null).let { it == null || it == mark(system) }
    }
    /** Not on the main thread. Just before a game of [system] starts. A preset the player saved in RetroArch stays. */
    fun dress(core: String, system: String) {
        val folder = Mirror.folder(core) ?: return
        val dir = list(prefs.getString("config", null) ?: return)[folder]?.id ?: return
        val there = list(dir)
        // Android gives a text that ends with a new line back with spaces after it, once FITA was closed.
        if (Mirror.kinds.any { k -> there["$folder.$k"]?.let(::read)?.let { it.trimEnd() != prefs.getString("text.$folder.$k", null)?.trimEnd() } == true }) { android.util.Log.i("FITA", "$folder has a preset of the player's own"); return }
        wear(folder, system, dir, there)
    }

    /** Not on the main thread. Again after a choice changed. */
    fun turnOn() {
        val config = prefs.getString("config", null) ?: error("Choose RetroArch's folder first.")
        val top = list(config); val book = book()
        shader(config, top)
        if (!on) inherit()
        // From here on it has to be undone, also if it stops halfway.
        prefs.edit().putBoolean("on", true).apply()
        for (core in Mirror.cores.keys) {
            val fresh = top[core] == null
            val dir = folder(config, core, top); val there = if (fresh) emptyMap() else list(dir)
            val cfg = there["$core.cfg"]?.let(::read)
            if (!book.has(core)) {
                // What was there, before anything of it changes.
                val o = JSONObject().put("fresh", fresh).put("cfg", cfg ?: JSONObject.NULL)
                for (k in Mirror.kinds) o.put(k, there["$core.$k"]?.let(::read)?.takeIf { !Mirror.ours(it) } ?: JSONObject.NULL)
                book.put(core, o); keep(book)
            }
            wear(core, prefs.getString("worn.$core", null) ?: Mirror.mainOf(core).id, dir, there)
        }
    }

    /** The shaders that were chosen beside a game in FITA's own player go on, now on the game only. */
    private fun inherit() {
        val player = context.getSharedPreferences("player", Context.MODE_PRIVATE)
        for ((key, v) in player.all) {
            val who = key.removePrefix("shader."); val p = v as? String ?: continue
            if (who == key || Mirror.systems.none { it.id == sys(who) } || look(who) != Mirror.Look.NONE.name) continue
            if (plain(p)) { look(listOf(who), p); continue }
            if (bare(p) !in shaders || !file(bare(p)).isFile) continue
            if (runCatching { val b = bare(p); Slang.before(listOf(Slang.Part(b, Slang.flat(b, { File(home(b), it).readText() }), "")), 640 to 480, "", emptyList()) }.isSuccess) look(listOf(who), p)
        }
    }

    /** True when [core]'s games have their bars filled. */
    fun fills(core: String?) = on && core != null && Mirror.folder(core) != null
    /** True for one of FITA's looks, which every video driver can draw. */
    fun plain(look: String) = simple(look) != null
    /** Not on the main thread. The same choice from beside a game: gives back the preset to draw it with now. */
    fun wear(core: String, system: String, look: String, kind: String, say: (String) -> Unit): File {
        if (plain(look)) { look(listOf(system), look); restyle(listOf(system)) } else choose(listOf(system), look, say)
        if (!worn(core, system)) dress(core, system)
        val folder = Mirror.folder(core)!!
        return File(folder(), "$folder/$folder.$kind")
    }

    /** Not on the main thread. Everything as it was, and what the player changed since stays. */
    fun turnOff() {
        val config = prefs.getString("config", null) ?: return
        val top = list(config); val book = book()
        for (core in Mirror.cores.keys) {
            val dir = top[core]?.id; val was = book.optJSONObject(core)
            if (dir != null) {
                val there = list(dir)
                fun old(k: String) = if (was == null || was.isNull(k)) null else was.getString(k)
                for (k in Mirror.kinds) { val d = there["$core.$k"] ?: continue; if (Mirror.ours(read(d))) old(k)?.let { write(dir, "$core.$k", it, there) } ?: drop(d) }
                if (was != null) there["$core.cfg"]?.let { d -> Mirror.without(read(d), old("cfg"))?.let { write(dir, "$core.cfg", it, there) } ?: drop(d) }
                if (was?.optBoolean("fresh") == true && list(dir).isEmpty()) drop(Doc(dir, true))
            }
            if (was != null) { book.remove(core); keep(book) }
        }
        top[Mirror.HOME]?.let { h -> val inside = list(h.id); for (f in Mirror.files + Mirror.SHADERS) inside[f]?.let(::drop); if (list(h.id).isEmpty()) drop(h) }
        placed.clear()
        prefs.edit().apply { putBoolean("on", false); for (core in Mirror.cores.keys) { remove("worn.$core"); remove("mark.$core"); for (k in Mirror.kinds) remove("text.$core.$k") }; remove("placed") }.apply()
    }

    companion object {
        /** For all of FITA: the shelf's page and the one beside a game put shaders in the same folder. */
        private val placed = HashSet<String>()
        @Volatile private var seen: Pair<Int, Int>? = null
        /** From the shelf, which is on the screen games are on. */
        fun measure(shelf: android.app.Activity) {
            val p = android.graphics.Point(); @Suppress("DEPRECATION") shelf.windowManager.defaultDisplay.getRealSize(p)
            if (p.x > 0 && p.y > 0) seen = maxOf(p.x, p.y) to minOf(p.x, p.y)
        }
    }
}
