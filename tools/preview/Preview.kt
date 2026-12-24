import app.mussi.fita.core.*
import java.io.File

/**
 * Draws nothing itself: writes what the shelf wants drawn at chosen moments,
 * for render.py to draw with the app's own shaders. A look at the shelf
 * without a device.
 */
fun main(args: Array<String>) {
    val out = File(args[0]).apply { mkdirs() }
    val shots = args.drop(1).map { it.split(':') } // name:systems,..:index:open|insert seconds:aspect
    val shaders = mapOf("solid.vert" to Shaders.SOLID_VERTEX, "solid.frag" to Shaders.SOLID_FRAGMENT, "room.vert" to Shaders.ROOM_VERTEX,
        "room.frag" to Shaders.ROOM_FRAGMENT, "shade.vert" to Shaders.SHADE_VERTEX, "shade.frag" to Shaders.SHADE_FRAGMENT)
    shaders.forEach { (n, t) -> File(out, n).writeText(t) }
    val decks = HashMap<String, List<Deck>>()
    val meshes = LinkedHashMap<Mesh, Int>()
    fun nums(f: FloatArray) = f.joinToString(",", "[", "]")
    for ((name, list, index, presses, aspect) in shots) {
        val systems = list.split(',').map { Systems[it]!! }
        val boxes = systems.map { Models.box(it) }
        val shelf = Shelf({ boxes[it] }, { Models.media(systems[it]) }, { systems[it].id }, { i -> decks.getOrPut(systems[i].id) { File("app/src/main/assets/decks/${systems[i].id}.deck").takeIf { it.exists() }?.let { listOf(Deck.read(systems[i].id, it.readBytes())) } ?: emptyList() }.firstOrNull() }, { File("app/src/main/assets/slots/${systems[it].id}_front.webp").exists() })
        shelf.show(systems.size, index.toInt())
        // "a1.0a.6" presses A, waits a second, presses A, waits .6.
        Regex("([a-z]?)([0-9.]+)").findAll(presses).forEach { m ->
            when (m.groupValues[1]) { "a" -> shelf.press(); "b" -> shelf.back(); "r" -> shelf.move(1); "l" -> shelf.move(-1) }
            var t = m.groupValues[2].toFloat()
            while (t > 0) { shelf.step(minOf(t, 1 / 60f)); t -= 1 / 60f }
        }
        val lobby = name.startsWith("lobby")
        val seen = shelf.frame(aspect.toFloat(), if (lobby) 1f else 0f)
        val shadesHere = ArrayList(seen.shades)
        val consoles = if (!lobby) emptyList() else Lobby().run {
            show(System.getProperty("shapes").split(',').map { it.split('=') }.associate { it[0] to it[1].toFloat() }.let { all -> systems.map { all[it.id] ?: 1f } }, index.toInt())
            draws(0f)
        }
        // "shelf_wave": what the capybara is doing, after the last underscore.
        val capy = Capy(kotlin.random.Random(System.getProperty("film")?.toInt() ?: name.sumOf { it.code })).apply {
            fit(aspect.toFloat())
            fun run(seconds: Float) { var t = seconds; while (t > 0) { step(1 / 60f); t -= 1 / 60f } }
            when (name.substringAfterLast('_', "")) {
                "run" -> run(.35f); "wave" -> run(1.4f); "cheer" -> { run(4f); cheer(); run(.3f) }
                "jump" -> { run(4f); jump(); run(.42f) }; "alone" -> run(45f); "kick" -> { run(4f); while (doing != Capy.Doing.KICKING) poke(); run(.25f) }; "love" -> { run(4f); love(); run(.75f) }; "play" -> { run(4f); while (doing != Capy.Doing.PLAYING) { stir(); run(30f) } }; "sleep" -> { late = true; run(45f) }; "hurray" -> { run(4f); while (doing != Capy.Doing.HURRAY) poke(); run(.25f) }; else -> run(4.5f + if (System.getProperty("film") == null) 0f else Regex("[0-9.]+").findAll(presses).sumOf { it.value.toDouble() }.toFloat())
            }
        }.draws()
        val f = Frame(seen.view, seen.project, seen.eye, seen.draws + consoles + capy, shadesHere, seen.board, seen.slot, seen.dark, seen.stage, seen.near, seen.on)
        fun draw(d: Draw): String {
            val id = meshes.getOrPut(d.part.mesh) { meshes.size }
            return """{"mesh":$id,"at":${nums(d.at.m)},"game":${d.game},"alpha":${d.alpha},"light":${d.light},"surface":${d.part.surface.id},"colour":${d.part.colour},"picture":"${d.part.picture}"}"""
        }
        File(out, "$name.json").writeText("""{"aspect":$aspect,"view":${nums((f.project * f.view).m)},"eye":${nums(f.eye)},"dark":${f.dark},"games":[${systems.joinToString(",") { "\"${it.id}\"" }}],"front":${shelf.index},"blur":${if (lobby) 0 else 1},
"draws":[${f.draws.joinToString(",\n", transform = ::draw)}],"board":${draw(f.board)},"edge":${Models.EDGE},"slot":[${f.slot.joinToString(",\n", transform = ::draw)}],
"near":${f.near},"on":${f.on},"stage":[${f.stage.joinToString(",") { l -> """{"deep":${l.deep},"draws":[${l.draws.joinToString(",", transform = ::draw)}]}""" }}],
"shades":[${f.shades.joinToString(",") { "[${it.x},${it.z},${it.w},${it.d},${it.turn},${it.strength}]" }}]}""")
    }
    File(out, "meshes.json").writeText(meshes.keys.joinToString(",\n", "[", "]") { """{"v":${nums(it.corners)},"i":${it.order.joinToString(",", "[", "]")}}""" })
}
