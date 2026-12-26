package app.mussi.fita.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * One folder, kept the same here and in the player's cloud: new and changed
 * files go both ways, and so does deleting. What a file was before is kept in
 * [OLD] inside the folder for a while, so nothing is lost by a mistake.
 */
class Twin(private val root: File, private val record: File, private val far: Far, private val device: String, private val clock: () -> Long = System::currentTimeMillis) {
    /** A file in the cloud. [path] is inside the folder, with "/". */
    class Node(val id: String, val path: String, val print: String, val time: Long, val size: Long)
    interface Far {
        fun all(): List<Node>
        /** Puts it in [to]; gives back its fingerprint as it arrived. */
        fun get(node: Node, to: File): String
        fun put(path: String, from: File, print: String, time: Long, over: Node?): Node
        fun drop(node: Node)
        /** True only when it is certain that it was deleted there. */
        fun gone(id: String): Boolean
    }
    class Trouble(message: String) : Exception(message)
    class Done(val sent: Int, val got: Int, val dropped: Int, val both: List<String>, val whole: Boolean) { val quiet get() = sent + got + dropped == 0 && both.isEmpty() }

    enum class Do { NOTHING, SEND, FETCH, DROP_THERE, DROP_HERE, BOTH, FORGET }

    private class Here(val path: String, val file: File, val size: Long, val time: Long, val print: String)
    /** What both had when they were last the same. [size] and [time] are this device's, to know the file again without reading it. */
    private class Last(val path: String, val print: String, val id: String, val size: Long, val time: Long)

    fun run(receive: Boolean = false, stop: () -> Boolean = { false }, tell: (String) -> Unit = {}): Done {
        if (!root.isDirectory) throw Trouble("The folder ${OwnSync.inside(root.path)} isn't there.")
        val last = ConcurrentHashMap(read()); val here = scan(last, stop) ?: return Done(0, 0, 0, emptyList(), false)
        val there = HashMap<String, Node>()
        // Two of one name, when two devices sent it in one moment: the newest counts.
        for (n in far.all().sortedByDescending { it.time }) if (safe(n.path)) there.putIfAbsent(key(n.path), n)
        val wipedHere = wiped(last.keys, here.keys); val wipedThere = wiped(last.keys, there.keys)
        val sent = AtomicInteger(); val got = AtomicInteger(); val dropped = AtomicInteger(); val both = java.util.Collections.synchronizedList(ArrayList<String>())
        val jobs = ArrayList<() -> Unit>()
        fun same(h: Here, n: Node) { last[key(h.path)] = Last(h.path, h.print, n.id, h.size, h.time) }
        fun send(h: Here, n: Node?) { val made = far.put(n?.path ?: h.path, h.file, h.print, h.time, n); last[key(h.path)] = Last(h.path, made.print, made.id, h.size, h.time); sent.incrementAndGet() }
        fun fetch(h: Here?, n: Node, beside: String? = null) {
            // Written over only if it is still as it was looked at.
            if (h != null && beside == null && changed(h)) return
            val path = beside ?: h?.path ?: n.path; val to = File(root, path); val dir = to.parentFile!!
            if (!to.canonicalPath.startsWith(root.canonicalPath + File.separator)) return
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw Trouble("The folder ${dir.name} couldn't be made.")
            val part = File(dir, "$PART${java.util.UUID.randomUUID()}")
            try {
                if (far.get(n, part) != n.print) throw Trouble("${to.name} didn't arrive whole.")
                if (stop()) return
                if (h != null && beside == null && changed(h)) return
                if (h == null && beside == null && to.exists()) return
                if (to.exists()) aside(to, path)
                if (!part.renameTo(to)) throw Trouble("${to.name} couldn't be written.")
                to.setLastModified(n.time)
                if (beside == null) last[key(path)] = Last(path, n.print, n.id, to.length(), to.lastModified())
                got.incrementAndGet()
            } finally { part.delete() }
        }
        for (k in here.keys + there.keys + last.keys) {
            val h = here[k]; val n = there[k]; val l = last[k]
            when (decide(h?.print, n?.print, l?.print, wipedHere, wipedThere)) {
                Do.NOTHING -> same(h!!, n!!)
                Do.FORGET -> last.remove(k)
                // Not in the list, but not deleted: the list is behind. The next time will do.
                Do.SEND -> if (!receive) jobs += { if (n != null || l == null || far.gone(l.id)) send(h!!, n) }
                Do.FETCH -> jobs += { fetch(h, n!!) }
                Do.DROP_THERE -> if (!receive) jobs += { far.drop(n!!); last.remove(k); dropped.incrementAndGet() }
                // The list can be a moment behind: asked about by itself first.
                Do.DROP_HERE -> jobs += { if (far.gone(l!!.id) && !changed(h!!)) { aside(h.file, h.path); last.remove(k); dropped.incrementAndGet() } }
                Do.BOTH -> {
                    val name = h!!.path.substringAfterLast('/')
                    // The newer one is used. The other stays beside it, under Syncthing's kind of name.
                    if (h.time >= n!!.time) { if (!receive) jobs += { if (SaveNames.conflict(name) == null) fetch(null, n, beside(h.path, n.time)); send(h, n); both += h.path } }
                    else jobs += {
                        if (!changed(h)) {
                            if (SaveNames.conflict(name) == null) h.file.copyTo(File(root, beside(h.path, h.time)), true).setLastModified(h.time)
                            fetch(h, n); both += h.path
                        }
                    }
                }
            }
        }
        val pool = Executors.newFixedThreadPool(4) { Thread(it, "fita-twin").apply { isDaemon = true } }; val left = AtomicInteger(jobs.size); var why: Throwable? = null; var skipped = false
        try {
            val all = jobs.map { j -> pool.submit { if (stop() || why != null) skipped = true else try { j() } catch (e: Throwable) { why = why ?: e }; val n = left.decrementAndGet(); if (n > 0 && jobs.size > 1) tell("$n ${if (n == 1) "file" else "files"} left") } }
            all.forEach { it.get() }
        } finally { pool.shutdownNow(); write(last); tidy() }
        why?.let { throw it }
        return Done(sent.get(), got.get(), dropped.get(), both.toList(), !skipped && !stop())
    }

    private fun changed(h: Here) = h.file.length() != h.size || h.file.lastModified() != h.time
    private fun beside(path: String, time: Long): String {
        val name = path.substringAfterLast('/'); val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date(time))
        val who = print(device.toByteArray()).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"[Character.digit(it, 16)] }.take(7).joinToString("")
        return path.dropLast(name.length) + name.take(dot) + ".sync-conflict-$stamp-$who" + name.drop(dot)
    }
    /** Out of the way, not away. */
    private fun aside(f: File, path: String) {
        val to = File(root, "$OLD/$path~${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date(clock()))}")
        to.parentFile!!.mkdirs(); to.delete()
        if (!f.renameTo(to)) throw Trouble("${f.name} couldn't be moved.")
        // Its age here counts from now.
        to.setLastModified(clock())
    }
    private fun tidy() { runCatching { val old = File(root, OLD); old.walkBottomUp().forEach { if (it.isFile && it.lastModified() < clock() - KEEP) it.delete() else if (it.isDirectory) it.delete() } } }

    /** Null: stopped. */
    private fun scan(last: Map<String, Last>, stop: () -> Boolean): Map<String, Here>? {
        val all = LinkedHashMap<String, Here>()
        fun look(dir: File, at: String): Boolean {
            for (f in (dir.listFiles() ?: throw Trouble("The folder ${OwnSync.inside(dir.path)} can't be read.")).sortedBy { it.name }) {
                if (stop()) return false
                if (f.name.startsWith(PART)) { if (f.lastModified() < clock() - 86_400_000) f.delete(); continue }
                val path = at + f.name; if (!safe(path)) continue
                if (f.isDirectory) { if (!look(f, "$path/")) return false; continue }
                val size = f.length(); val time = f.lastModified(); val l = last[key(path)]
                // A card's clock counts by twos: what is very new is read again.
                val print = if (l != null && l.size == size && l.time == time && time < clock() - 4000) l.print else print(f)
                all.putIfAbsent(key(path), Here(path, f, size, time, print))
            }
            return true
        }
        return if (look(root, "")) all else null
    }

    private fun read(): Map<String, Last> = runCatching { record.readLines().mapNotNull { x -> x.split('\t').takeIf { it.size == 5 }?.let { (print, id, size, time, path) -> key(path) to Last(path, print, id, size.toLong(), time.toLong()) } }.toMap() }.getOrDefault(emptyMap())
    private fun write(all: Map<String, Last>) {
        record.parentFile?.mkdirs(); val new = File(record.path + ".new")
        new.writeText(all.values.joinToString("") { "${it.print}\t${it.id}\t${it.size}\t${it.time}\t${it.path}\n" }); new.renameTo(record)
    }

    companion object {
        const val OLD = ".fita-old"
        private const val PART = ".fita-part-"
        private const val KEEP = 30L * 86_400_000
        /** Android's storage doesn't tell capitals from small letters. */
        private fun key(path: String) = path.lowercase()

        /**
         * By fingerprints: now [here], now [there], and [last], when they were
         * the same. A file changed on one side and deleted on the other stays.
         * After a side was [wiped], its files come back instead of going everywhere.
         */
        fun decide(here: String?, there: String?, last: String?, wipedHere: Boolean = false, wipedThere: Boolean = false): Do = when {
            here == null && there == null -> Do.FORGET
            here == there -> Do.NOTHING
            there == null -> if (last == null || here != last || wipedThere) Do.SEND else Do.DROP_HERE
            here == null -> if (last == null || there != last || wipedHere) Do.FETCH else Do.DROP_THERE
            here == last -> Do.FETCH
            there == last -> Do.SEND
            else -> Do.BOTH
        }
        /** Everything gone, or most of a lot: a new card or a reset, not someone tidying up. */
        fun wiped(last: Set<String>, now: Set<String>): Boolean { val gone = last.count { it !in now }; return gone > 0 && (gone == last.size || gone >= 10 && gone * 2 > last.size) }

        /** What is hidden stays on its device, like Syncthing's and FITA's own things. */
        fun safe(path: String) = path.isNotEmpty() && path.split('/').all { it.isNotBlank() && !it.startsWith(".") && !it.startsWith("~syncthing~") && it.none { c -> c < ' ' || c in "\\:*?\"<>|" } }

        /** A folder's ID, as Syncthing makes them: "k3f9a-x72mq". The same [seed], the same one. */
        fun tag(seed: String = java.util.UUID.randomUUID().toString()): String = java.security.MessageDigest.getInstance("SHA-256").digest(seed.toByteArray()).take(10).map { "abcdefghijkmnopqrstuvwxyz234567"[(it.toInt() and 255) % 31] }.joinToString("").let { it.take(5) + "-" + it.drop(5) }
        /** One the player typed, or null. */
        fun tagged(typed: String): String? = typed.trim().take(40).takeIf { t -> t.isNotEmpty() && t.all { it.isLetterOrDigit() && it.code < 128 || it in "-_." } }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        private fun print(b: ByteArray) = hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
        fun print(f: File): String { val d = java.security.MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return hex(d.digest()) }
    }
}
