package app.mussi.fita.core

/** How a system's games were sold: what the shelf builds in 3D. */
enum class Box {
    /** Cardboard: the top flap folds back and the cartridge rises out. */
    CARTON,
    /** A plastic case that opens like a book. */
    KEEP,
    /** The square disc case, with a clear lid. */
    JEWEL,
}

/** What is inside the box. */
enum class Media { TALL_CART, SMALL_CART, WIDE_CART, FRONT_CART, ROUND_CART, CURVED_CART, POCKET_CART, CARD, SLIM_CARD, CHIP, DISC, MINI_DISC, UMD }

/**
 * One console. Sizes are the real things' in millimetres, so a shelf mixes
 * them in their true proportions.
 */
class GameSystem(
    val id: String,
    val name: String,
    val folders: Set<String>,
    val extensions: Set<String>,
    val box: Box,
    /** Width, height and depth of the box. */
    val size: Triple<Float, Float, Float>,
    val media: Media,
    /** The box's plastic or card, and the cartridge's, as 0xRRGGBB. */
    val shell: Int,
    val cart: Int,
    /** RetroArch cores, the usual one first. Empty: standalone apps only. */
    val cores: List<String>,
)

object Systems {
    private fun s(vararg v: String) = v.toSet()
    private val ZIP = s("zip", "7z")
    private val DISCS = s("chd", "cue", "m3u", "iso")

    val all: List<GameSystem> = listOf(
        GameSystem("gb", "Game Boy", s("gb", "gameboy"), s("gb") + ZIP,
            Box.CARTON, Triple(126f, 126f, 22f), Media.TALL_CART, 0xB9BBC0, 0xA3A5A9, listOf("gambatte", "mgba", "sameboy")),
        GameSystem("gbc", "Game Boy Color", s("gbc", "gameboycolor"), s("gbc") + ZIP,
            Box.CARTON, Triple(126f, 126f, 22f), Media.TALL_CART, 0x4B3F8F, 0x3A3D46, listOf("gambatte", "mgba", "sameboy")),
        GameSystem("gba", "Game Boy Advance", s("gba", "gameboyadvance"), s("gba") + ZIP,
            Box.CARTON, Triple(126f, 126f, 22f), Media.SMALL_CART, 0x3B3F4A, 0x4A4D57, listOf("mgba", "gpsp", "vbam")),
        GameSystem("nes", "NES", s("nes", "famicom", "fc"), s("nes", "fds", "unf") + ZIP,
            Box.CARTON, Triple(127f, 178f, 24f), Media.FRONT_CART, 0x24262B, 0x8D8F93, listOf("fceumm", "nestopia", "mesen")),
        GameSystem("snes", "Super Nintendo", s("snes", "sfc", "superfamicom", "supernintendo"), s("sfc", "smc") + ZIP,
            Box.CARTON, Triple(178f, 127f, 30f), Media.WIDE_CART, 0x24262B, 0xA9A8AE, listOf("snes9x", "bsnes", "mesen-s")),
        GameSystem("n64", "Nintendo 64", s("n64", "nintendo64"), s("n64", "z64", "v64") + ZIP,
            Box.CARTON, Triple(184f, 130f, 30f), Media.ROUND_CART, 0x24262B, 0x85888E, listOf("mupen64plus_next_gles3", "parallel_n64")),
        GameSystem("nds", "Nintendo DS", s("nds", "ds"), s("nds") + ZIP,
            Box.KEEP, Triple(136f, 123f, 15f), Media.CARD, 0x24262A, 0x34363B, listOf("melondsds", "melonds", "desmume")),
        GameSystem("3ds", "Nintendo 3DS", s("3ds", "n3ds"), s("3ds", "cci", "cxi", "app", "3dsx", "zcci", "zcxi", "z3dsx"),
            Box.KEEP, Triple(136f, 123f, 13f), Media.CARD, 0xE6E8EC, 0xD9DBDF, listOf("citra")),
        GameSystem("gc", "GameCube", s("gc", "gamecube", "ngc"), s("iso", "gcm", "rvz", "gcz", "ciso", "wia", "tgc", "m3u"),
            Box.KEEP, Triple(135f, 190f, 15f), Media.MINI_DISC, 0x1F2126, 0x9FA3AA, listOf("dolphin")),
        GameSystem("wii", "Wii", s("wii"), s("iso", "rvz", "gcz", "ciso", "wia", "wbfs", "wad", "m3u"),
            Box.KEEP, Triple(135f, 190f, 15f), Media.DISC, 0xEDEFF2, 0xB4B8BF, listOf("dolphin")),
        GameSystem("switch", "Nintendo Switch", s("switch", "nsw", "ns", "nx", "peanutsnative", "banananative"), s("nsp", "xci", "nro", "nsz", "xcz", "nup", "nutshell"),
            Box.KEEP, Triple(105f, 170f, 11f), Media.CHIP, 0xD8DADF, 0x2A2C31, emptyList()),
        GameSystem("mastersystem", "Master System", s("mastersystem", "sms"), s("sms") + ZIP,
            Box.KEEP, Triple(133f, 183f, 26f), Media.WIDE_CART, 0xEDEFF2, 0x26282C, listOf("genesis_plus_gx", "picodrive")),
        GameSystem("megadrive", "Mega Drive / Genesis", s("megadrive", "genesis", "md"), s("md", "gen", "bin", "smd") + ZIP,
            Box.KEEP, Triple(133f, 183f, 26f), Media.CURVED_CART, 0x1D1F23, 0x222428, listOf("genesis_plus_gx", "picodrive")),
        GameSystem("gamegear", "Game Gear", s("gamegear", "gg"), s("gg") + ZIP,
            Box.CARTON, Triple(110f, 142f, 22f), Media.POCKET_CART, 0x24262B, 0x26282C, listOf("genesis_plus_gx", "gearsystem")),
        GameSystem("dreamcast", "Dreamcast", s("dreamcast", "dc"), s("gdi", "cdi", "chd", "m3u", "cue"),
            Box.JEWEL, Triple(142f, 125f, 11f), Media.DISC, 0xE9EBEF, 0xB4B8BF, listOf("flycast")),
        GameSystem("psx", "PlayStation", s("psx", "ps1", "playstation"), s("pbp") + DISCS,
            Box.JEWEL, Triple(142f, 125f, 11f), Media.DISC, 0x24262A, 0x35373D, listOf("pcsx_rearmed", "swanstation", "mednafen_psx_hw")),
        GameSystem("ps2", "PlayStation 2", s("ps2", "playstation2"), s("cso", "gz") + DISCS,
            Box.KEEP, Triple(135f, 190f, 15f), Media.DISC, 0x1F2126, 0xB4B8BF, listOf("play")),
        GameSystem("psp", "PSP", s("psp"), s("iso", "cso", "pbp", "chd"),
            Box.KEEP, Triple(104f, 177f, 15f), Media.UMD, 0xE3E5E9, 0xD2D5DA, listOf("ppsspp")),
        GameSystem("pcengine", "PC Engine / TurboGrafx-16", s("pcengine", "pce", "tg16", "turbografx16"), s("pce", "chd", "cue") + ZIP,
            Box.JEWEL, Triple(142f, 125f, 11f), Media.SLIM_CARD, 0x24262A, 0xE9EBEF, listOf("mednafen_pce_fast", "mednafen_pce")),
        GameSystem("atari2600", "Atari 2600", s("atari2600", "2600"), s("a26", "bin") + ZIP,
            Box.CARTON, Triple(140f, 178f, 28f), Media.FRONT_CART, 0x24262B, 0x1E2024, listOf("stella")),
        GameSystem("lynx", "Atari Lynx", s("atarilynx", "lynx"), s("lnx") + ZIP,
            Box.CARTON, Triple(110f, 142f, 22f), Media.SLIM_CARD, 0x24262B, 0x3A3D44, listOf("handy", "mednafen_lynx")),
        GameSystem("ngp", "Neo Geo Pocket", s("ngp", "ngpc", "neogeopocket"), s("ngp", "ngc") + ZIP,
            Box.CARTON, Triple(105f, 130f, 22f), Media.POCKET_CART, 0x24262B, 0x565A63, listOf("mednafen_ngp")),
        GameSystem("wonderswan", "WonderSwan", s("wonderswan", "ws", "wonderswancolor", "wsc"), s("ws", "wsc") + ZIP,
            Box.CARTON, Triple(95f, 130f, 20f), Media.POCKET_CART, 0x24262B, 0x4C5058, listOf("mednafen_wswan")),
    )

    private val byId = all.associateBy { it.id }
    private val byFolder = all.flatMap { sys -> sys.folders.map { it to sys } }.toMap()

    operator fun get(id: String): GameSystem? = byId[id]

    /** The system a folder of games is for: "Game Boy Advance", "gba", "GBA". */
    fun ofFolder(name: String): GameSystem? {
        val plain = name.trim().lowercase()
        return byFolder[plain] ?: byFolder[plain.filter { it.isLetterOrDigit() }]
            ?: all.firstOrNull { it.name.equals(name.trim(), true) }
    }

    fun accepts(system: GameSystem, file: String): Boolean =
        !file.startsWith(".") && file.substringAfterLast('.', "").lowercase() in system.extensions
}
