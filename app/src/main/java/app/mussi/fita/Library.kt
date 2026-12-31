package app.mussi.fita

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.mussi.fita.core.Discs
import app.mussi.fita.core.Folders
import app.mussi.fita.core.GameSystem
import app.mussi.fita.core.SwitchFiles
import app.mussi.fita.core.Systems
import app.mussi.fita.core.Titles
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One of a game's discs. */
class Disc(val file: String, val rom: Uri, val path: String?)

/** One game on the shelf, and the pictures found for it. */
class Game(
    val system: GameSystem,
    val file: String,
    val rom: Uri,
    /** Its real place, for RetroArch: it reads paths, not documents. */
    val path: String?,
    val art: Map<String, Uri>,
    /** From a gamelist.xml, when there is one. */
    val about: String = "",
    val facts: String = "",
    /** In bytes, -1 when not known. */
    val size: Long = -1,
    /** In their order, when there are more than one. */
    val discs: List<Disc> = emptyList(),
) {
    /** The one to start with, only for the next time. */
    var first = 0
    fun with(art: Map<String, Uri> = this.art, about: String = this.about, facts: String = this.facts, discs: List<Disc> = this.discs) = Game(system, file, rom, path, art, about, facts, size, discs)
    /** The game as its disc number [n] alone, for an emulator that takes one. */
    fun disc(n: Int) = discs.getOrNull(n)?.takeIf { it.rom != rom && !file.endsWith(".m3u", true) }?.let { Game(system, it.file, it.rom, it.path, art, about, facts, size, discs) } ?: this

    val title = Titles.of(file)
    val id get() = rom.toString()
    /** The same when its folder moves: favorites and play time go by it. */
    val key get() = "${system.id}/$file"
}

/** The ROM folders and ES-DE's artwork folder, read once and remembered. */
object Library {
    /** ES-DE's folder names under downloaded_media/<system>. */
    val ART = listOf("covers", "backcovers", "spines", "screenshots", "titlescreens", "physicalmedia", "marquees", "fanart")
    private val PICTURES = setOf("png", "jpg", "jpeg", "webp")

    private class Entry(val name: String, val id: String, val folder: Boolean, val size: Long)

    private fun list(context: Context, tree: Uri, id: String): List<Entry> {
        val doc = DocumentsContract.Document.COLUMN_DOCUMENT_ID
        val name = DocumentsContract.Document.COLUMN_DISPLAY_NAME
        val type = DocumentsContract.Document.COLUMN_MIME_TYPE
        val found = ArrayList<Entry>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(doc, name, type, DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use {
            while (it.moveToNext()) found += Entry(it.getString(1) ?: continue, it.getString(0),
                it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR, if (it.isNull(3)) -1 else it.getLong(3))
        } ?: error("The folder can't be read")
        return found
    }

    /** What a scan found, and the ROM folders it couldn't read. */
    class Scan(val games: List<Game>, val lost: List<Uri>)

    /** The folder of all systems, or one system's folder on its own. */
    private fun systems(context: Context, roms: Uri): List<Pair<GameSystem, String>> {
        val root = DocumentsContract.getTreeDocumentId(roms)
        // Read even when it is one system's: a card that is out has to show.
        val inside = list(context, roms, root)
        return Folders.own(root)?.let { listOf(it to root) }
            ?: inside.filter { it.folder }.mapNotNull { f -> Systems.ofFolder(f.name)?.to(f.id) }
    }

    /** True when the game was found in this ROM folder. */
    fun lies(game: Game, roms: Uri) = game.rom.authority == roms.authority &&
        runCatching { DocumentsContract.getTreeDocumentId(game.rom) == DocumentsContract.getTreeDocumentId(roms) }.getOrDefault(false)

    /** True when a ROM folder can be reached. Asks for the folder itself, not
     *  for what is in it: quick on a big card too, but not for the main thread. */
    fun here(context: Context, roms: Uri): Boolean = runCatching {
        val folder = DocumentsContract.buildDocumentUriUsingTree(roms, DocumentsContract.getTreeDocumentId(roms))
        context.contentResolver.query(folder, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    /** The games in ROM folders that can't be reached now, by [Game.id]. */
    fun away(context: Context, roms: List<Uri>, games: List<Game>): Set<String> {
        val lost = roms.filter { !here(context, it) }
        return if (lost.isEmpty()) emptySet() else games.filter { g -> lost.any { lies(g, it) } }.mapTo(HashSet()) { it.id }
    }

    /** The same for copies of one game in two ROM folders. */
    private fun spot(game: Game): String = if (game.rom.authority != "com.android.externalstorage.documents") game.id
        else Folders.spot(game.system, DocumentsContract.getTreeDocumentId(game.rom), DocumentsContract.getDocumentId(game.rom))

    /** By system: where ES-DE's pictures lie, and its game lists. [media] is ES-DE's own folder, or the downloaded_media inside it. */
    private fun esde(context: Context, media: Uri): Pair<Map<String, String>, Map<String, String>> {
        fun bySystem(id: String) = list(context, media, id).filter { it.folder }.mapNotNull { f -> Systems.ofFolder(f.name)?.let { it.id to f.id } }.toMap()
        val top = DocumentsContract.getTreeDocumentId(media)
        val inside = list(context, media, top).filter { it.folder }.associate { it.name.lowercase() to it.id }
        return bySystem(inside["downloaded_media"] ?: top) to (inside["gamelists"]?.let { runCatching { bySystem(it) }.getOrNull() } ?: emptyMap())
    }

    /** One file of the player's own artwork. */
    class Piece(val system: String, val kind: String, val name: String, val uri: Uri, val size: Long)

    /** A system's pictures, and the manuals ES-DE keeps beside them. */
    private fun pieces(context: Context, media: Uri, folder: String, system: String = ""): List<Piece> = list(context, media, folder).filter { it.folder }.flatMap { k ->
        val kind = k.name.lowercase(); val ends = if (kind in ART) PICTURES else if (kind == "manuals") setOf("pdf") else return@flatMap emptyList<Piece>()
        runCatching { list(context, media, k.id) }.getOrDefault(emptyList()).filter { !it.folder && it.name.substringAfterLast('.', "").lowercase() in ends }
            .map { Piece(system, kind, it.name, DocumentsContract.buildDocumentUriUsingTree(media, it.id), it.size) }
    }

    /** All of the player's own artwork that is for these games. Slow. */
    fun yours(context: Context, media: Uri, games: List<Game>): List<Piece> {
        val keys = games.groupBy({ it.system.id }) { g -> (g.discs.map { it.file } + g.file).map(Titles::key) }.mapValues { it.value.flatten().toHashSet() }
        // A Switch game's pictures can be called otherwise than its file: all of them go.
        return esde(context, media).first.flatMap { (system, folder) -> keys[system]?.let { mine -> pieces(context, media, folder, system).filter { system == "switch" || Titles.key(it.name) in mine } }.orEmpty() }
            .distinctBy { Triple(it.system, it.kind, Titles.key(it.name)) }
    }

    /** Reads everything again. Slow on a big card: never on the main thread.
     *  A folder that can't be read, like one on a card that is out, keeps the
     *  games [before] had from it. [tell] hears the system being read and the
     *  games found so far. */
    fun scan(context: Context, roms: List<Uri>, media: Uri?, before: List<Game>, tell: (String, Int) -> Unit): Scan {
        val lost = ArrayList<Uri>()
        val trees = roms.mapNotNull { tree -> runCatching { tree to systems(context, tree) }.onFailure { lost += tree }.getOrNull() }
        if (trees.isEmpty()) error("No ROM folder can be read")
        var mediaFolders = emptyMap<String, String>()
        var listFolders = emptyMap<String, String>()
        if (media != null) runCatching { esde(context, media).let { (pictures, lists) -> mediaFolders = pictures; listFolders = lists } }
        fun picturesOf(system: GameSystem): Map<String, Map<String, Uri>> {
            val pictures = HashMap<String, Map<String, Uri>>()
            // A copy of the player's own artwork, where their folder isn't here.
            pictures += Covers.yours(context, system.id)
            mediaFolders[system.id]?.let { id ->
                for ((kind, all) in runCatching { pieces(context, media!!, id) }.getOrDefault(emptyList()).groupBy { it.kind })
                    pictures[kind] = pictures[kind].orEmpty() + all.associate { Titles.key(it.name) to it.uri }
            }
            Covers.manuals(context, system.id).let { if (it.isNotEmpty()) pictures["manuals"] = it + pictures["manuals"].orEmpty() }
            // FITA's own downloads, where the player's folder has nothing.
            for ((kind, all) in Covers.mine(context, system.id)) pictures[kind] = all + pictures[kind].orEmpty()
            for ((kind, all) in Covers.picked(context, system.id)) pictures[kind] = pictures[kind].orEmpty() + all
            return pictures
        }
        // A system can have games in more than one folder: its pictures are looked for once.
        val art = HashMap<String, Map<String, Map<String, Uri>>>()
        val found = ArrayList<List<Game>>()
        for ((tree, folders) in trees) {
            val games = ArrayList<Game>(); val sofar = found.sumOf { it.size }
            for ((system, folder) in folders) {
                tell(system.name, sofar + games.size)
                val pictures = art.getOrPut(system.id) { picturesOf(system) }
                val facts = HashMap<String, Gamelist.Entry>()
                fun read(tree: Uri, dir: String) = runCatching {
                    list(context, tree, dir).firstOrNull { !it.folder && it.name.equals("gamelist.xml", true) }?.let { f ->
                        context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, f.id))?.use { facts += Gamelist.read(it) }
                    }
                }
                read(tree, folder)
                listFolders[system.id]?.let { read(media!!, it) }
                collect(context, tree, folder, "", system, pictures, facts, Covers.told(context, system.id), games, 0)
                tell(system.name, sofar + games.size)
            }
            found += games
        }
        // Last, so a copy that can be played now goes before one that can't.
        for (tree in lost) found += before.filter { lies(it, tree) }
        return Scan(sorted(boxes(Folders.once(found, ::spot))), lost)
    }

    /** All games, with one box for each Switch game's files wherever they lie: its updates and add-ons aren't games. */
    private fun boxes(games: List<Game>): List<Game> {
        val files = games.filter { it.system.id == "switch" }
        val box = SwitchFiles.boxes(files.map { it.file to it.size }).mapTo(HashSet()) { files[it].id }
        return discs(games.filter { it.system.id != "switch" || it.id in box })
    }

    /** One box for all discs of a game. The first one's box has what pictures the others have beside. */
    private fun discs(games: List<Game>): List<Game> {
        val out = ArrayList<Game>(games.size)
        for ((_, some) in games.groupBy { it.system.id }) {
            if (some.none { Discs.number(it.file) != null }) { out += some; continue }
            for ((at, all) in Discs.boxes(some.map { it.file })) {
                val g = some[at]; if (all.isEmpty()) { out += g; continue }
                // Those that were already in this box, and those that came now.
                val every = (all.flatMap { i -> some[i].discs.ifEmpty { listOf(Disc(some[i].file, some[i].rom, some[i].path)) } } + g.discs).distinctBy { it.rom }.sortedBy { Discs.number(it.file) ?: 0 }
                out += g.with(art = all.map { some[it].art }.fold(g.art) { a, b -> b + a }, discs = every)
            }
        }
        return out
    }

    private fun sorted(games: List<Game>): List<Game> {
        val order = Systems.all.withIndex().associate { it.value.id to it.index }
        return games.sortedWith(compareBy({ order[it.system.id] }, { Titles.sortKey(it.title) }, { it.file }))
    }

    /** The library with a few games more. */
    fun with(library: List<Game>, more: List<Game>): List<Game> = more.mapTo(HashSet()) { it.id }.let { new -> sorted(boxes(library.filter { it.id !in new } + more)) }

    // ---- Putting games in ----------------------------------------------

    fun writable(context: Context, roms: Uri) = context.contentResolver.persistedUriPermissions.any { it.uri == roms && it.isWritePermission }

    /** The document called [name] in a folder, and its size. */
    fun find(context: Context, tree: Uri, folder: String, name: String): Pair<String, Long>? {
        val c = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_SIZE)
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder), c, null, null, null)?.use {
            while (it.moveToNext()) if (it.getString(1).equals(name, true)) return it.getString(0) to it.getLong(2)
        } ?: error("Your ROM folder can't be read. Choose it again.")
        return null
    }

    fun folder(context: Context, tree: Uri, parent: String, name: String): String =
        list(context, tree, parent).firstOrNull { it.folder && it.name.equals(name, true) }?.id
            ?: DocumentsContract.createDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, parent), DocumentsContract.Document.MIME_TYPE_DIR, name)?.let(DocumentsContract::getDocumentId)
            ?: error("A folder can't be made in your ROM folder.")

    /** Where a system's games lie, made when there is no such folder yet. */
    fun home(context: Context, roms: Uri, system: GameSystem): String {
        val root = DocumentsContract.getTreeDocumentId(roms)
        Folders.own(root)?.let { own ->
            check(own === system) { "Your ROM folder is the one of ${own.name} only. Choose the folder above it." }
            return root
        }
        return list(context, roms, root).firstOrNull { it.folder && Systems.ofFolder(it.name) === system }?.id ?: folder(context, roms, root, system.id)
    }

    private fun collect(context: Context, roms: Uri, folder: String, called: String, system: GameSystem,
                        pictures: Map<String, Map<String, Uri>>, facts: Map<String, Gamelist.Entry>, told: Map<String, Pair<String, String>>, into: MutableList<Game>, depth: Int) {
        val switch = system.id == "switch"
        for (e in runCatching { list(context, roms, folder) }.getOrDefault(emptyList())) {
            if (e.folder) { if (depth < 2 && !e.name.startsWith(".") && !(switch && SwitchFiles.parts(called, e.name))) collect(context, roms, e.id, e.name, system, pictures, facts, told, into, depth + 1); continue }
            if (!Systems.accepts(system, e.name)) continue
            val key = Titles.key(e.name)
            // A game's pictures are its native build's too, though the files aren't called the same.
            val same = if (switch) SwitchFiles.key(key) else ""
            into += Game(system, e.name, DocumentsContract.buildDocumentUriUsingTree(roms, e.id), pathOf(roms, e.id),
                pictures.mapNotNull { (kind, all) -> (all[key] ?: if (same.isEmpty()) null else all.entries.firstOrNull { SwitchFiles.key(it.key) == same }?.value)?.let { kind to it } }.toMap(),
                facts[e.name.lowercase()]?.about.orEmpty().ifEmpty { told[key]?.first.orEmpty() }, facts[e.name.lowercase()]?.facts.orEmpty().ifEmpty { told[key]?.second.orEmpty() }, e.size)
        }
    }

    /** The file's path on the device, when its storage has one. */
    fun pathOf(tree: Uri, id: String): String? {
        if (tree.authority != "com.android.externalstorage.documents") return null
        val volume = id.substringBefore(':')
        val rest = id.substringAfter(':', "")
        if (rest.isEmpty() && volume == "primary") return "/storage/emulated/0"
        if (rest.isEmpty() || ".." in rest.split('/')) return null
        return if (volume == "primary") "/storage/emulated/0/$rest" else "/storage/$volume/$rest"
    }

    // ---- Kept between starts, so the shelf is there at once ------------

    private fun file(context: Context) = File(context.filesDir, "library.json")

    fun keep(context: Context, games: List<Game>) {
        val all = JSONArray()
        for (g in games) all.put(JSONObject().put("s", g.system.id).put("f", g.file).put("r", g.rom.toString())
            .put("p", g.path ?: JSONObject.NULL).put("a", JSONObject(g.art.mapValues { it.value.toString() }))
            .put("d", g.about).put("i", g.facts).put("z", g.size).apply { if (g.discs.isNotEmpty()) put("n", JSONArray(g.discs.map { JSONObject().put("f", it.file).put("r", it.rom.toString()).put("p", it.path ?: JSONObject.NULL) })) })
        val next = File(context.filesDir, "library.json.new")
        next.writeText(all.toString())
        next.renameTo(file(context))
    }

    fun kept(context: Context): List<Game> = runCatching {
        val all = JSONArray(file(context).readText())
        (0 until all.length()).mapNotNull { i ->
            val o = all.getJSONObject(i)
            val art = o.getJSONObject("a")
            Game(Systems[o.getString("s")] ?: return@mapNotNull null, o.getString("f"), Uri.parse(o.getString("r")),
                if (o.isNull("p")) null else o.getString("p"), art.keys().asSequence().associateWith { Uri.parse(art.getString(it)) },
                o.optString("d"), o.optString("i"), o.optLong("z", -1),
                o.optJSONArray("n")?.let { n -> (0 until n.length()).map(n::getJSONObject).map { d -> Disc(d.getString("f"), Uri.parse(d.getString("r")), if (d.isNull("p")) null else d.getString("p")) } }.orEmpty())
        }.let(::boxes)
    }.getOrDefault(emptyList())
}
