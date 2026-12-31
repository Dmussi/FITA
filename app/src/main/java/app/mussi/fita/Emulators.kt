package app.mussi.fita

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.mussi.fita.core.SwitchFiles
import app.mussi.fita.core.Systems

/** FITA plays nothing itself: it hands a game to the player's own emulators. */
object Emulators {
    /** How an app is told which game to start. */
    internal enum class By { DATA, URI, TEXT, PATH }

    class App internal constructor(
        val name: String, val packages: List<String>, val systems: Set<String>,
        internal val screen: String, internal val by: By, internal val key: String = "",
        internal val action: String = Intent.ACTION_VIEW, internal val category: String? = null,
        internal val extras: Map<String, Boolean> = emptyMap(),
    )

    /** One way to play a system here: an app, and for RetroArch a core. */
    class Choice internal constructor(val id: String, val name: String, internal val pkg: String, internal val app: App?, internal val core: String?,
                                        /** One of GammaOS Nano's own, with the core it needs. */
                                        internal val nano: Nano.Kind? = null, internal val nanoCore: String? = null,
                                        /** FITA plays it itself. */
                                        val player: Boolean = false) { val outside get() = nano != null }

    private val RETROARCH = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")
    private const val SWITCH = "android.nfc.action.TECH_DISCOVERED"

    /** Makes Switch games into Android ones. What it built opens only there; any other Switch game it plays, or offers to build. */
    private val native = App("Peanuts Native", listOf("dev.nxnative.android.peanuts", "dev.bananative.android"), setOf("switch"), "Launch", By.DATA)

    private val apps = listOf(
        App("melonDS", listOf("me.magnum.melonds"), setOf("nds"), "me.magnum.melonds.ui.emulator.EmulatorActivity", By.URI, "uri", "me.magnum.melonds.LAUNCH_ROM"),
        App("melonDS Nightly", listOf("me.magnum.melonds.nightly"), setOf("nds"), "me.magnum.melonds.ui.emulator.EmulatorActivity", By.URI, "uri", "me.magnum.melonds.nightly.LAUNCH_ROM"),
        App("WatermelonDS", listOf("me.magnum.melondualds"), setOf("nds"), "me.magnum.melonds.ui.emulator.EmulatorActivity", By.URI, "uri", "me.magnum.melondualds.LAUNCH_ROM"),
        App("DraStic", listOf("com.dsemu.drastic"), setOf("nds"), "com.dsemu.drastic.DraSticActivity", By.DATA),
        App("Azahar", listOf("org.azahar_emu.azahar"), setOf("3ds"), "org.citra.citra_emu.activities.EmulationActivity", By.DATA),
        App("Azahar RF", listOf("io.github.rfandango.azahar"), setOf("3ds"), "org.citra.citra_emu.activities.EmulationActivity", By.DATA),
        App("Lime3DS", listOf("io.github.lime3ds.android"), setOf("3ds"), "org.citra.citra_emu.activities.EmulationActivity", By.DATA),
        App("Pizza Boy DS", listOf("com.pizzaemulators.pbds"), setOf("nds"), "MainActivity", By.TEXT, "rom_uri", Intent.ACTION_MAIN),
        App("Borked3DS", listOf("io.github.borked3ds.android"), setOf("3ds"), "io.github.borked3ds.android.activities.EmulationActivity", By.DATA),
        App("Citra MMJ", listOf("org.citra.emu"), setOf("3ds"), "org.citra.emu.ui.EmulationActivity", By.PATH, "GamePath"),
        App("Pizza Boy GBA", listOf("it.dbtecno.pizzaboygbapro", "it.dbtecno.pizzaboygba"), setOf("gba"), "MainActivity", By.TEXT, "rom_uri", Intent.ACTION_MAIN),
        App("Pizza Boy GB", listOf("it.dbtecno.pizzaboypro", "it.dbtecno.pizzaboy"), setOf("gb", "gbc"), "MainActivity", By.TEXT, "rom_uri", Intent.ACTION_MAIN),
        App("DuckStation", listOf("com.github.stenzek.duckstation"), setOf("psx"), "com.github.stenzek.duckstation.EmulationActivity", By.TEXT, "bootPath", Intent.ACTION_MAIN, extras = mapOf("resumeState" to false)),
        App("ARMSX1", listOf("com.nanodata.armsx"), setOf("psx"), "com.armsx2.BootSplashActivity", By.DATA),
        App("Joey64", listOf("com.joeysretro.joey64"), setOf("n64"), "MainActivity", By.DATA),
        App("M64Plus FZ", listOf("org.mupen64plusae.v3.fzurita.pro", "org.mupen64plusae.v3.fzurita", "org.mupen64plusae.v3.fzurita.amazon"), setOf("n64"), "paulscode.android.mupen64plusae.SplashActivity", By.DATA),
        App("Mupen64Plus AE", listOf("org.mupen64plusae.v3.alpha"), setOf("n64"), "paulscode.android.mupen64plusae.SplashActivity", By.DATA),
        App("Gopher64", listOf("io.github.gopher64.gopher64"), setOf("n64"), "SlintActivity", By.DATA),
        App("PPSSPP", listOf("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp"), setOf("psp"), "org.ppsspp.ppsspp.PpssppActivity", By.DATA, category = Intent.CATEGORY_DEFAULT),
        App("Flycast", listOf("com.flycast.emulator"), setOf("dreamcast"), "com.reicast.emulator.MainActivity", By.DATA),
        App("Redream", listOf("io.recompiled.redream"), setOf("dreamcast"), "io.recompiled.redream.MainActivity", By.DATA),
        App("Dolphin", listOf("org.dolphinemu.dolphinemu"), setOf("gc", "wii"), "org.dolphinemu.dolphinemu.ui.main.TvMainActivity", By.TEXT, "AutoStartFile", Intent.ACTION_MAIN, "android.intent.category.LEANBACK_LAUNCHER"),
        App("Dolphin MMJR", listOf("org.dolphinemu.mmjr", "org.mm.jr"), setOf("gc", "wii"), "org.dolphinemu.dolphinemu.ui.main.MainActivity", By.TEXT, "AutoStartFile", Intent.ACTION_MAIN),
        App("Eden", listOf("dev.eden.eden_emulator"), setOf("switch"), "org.yuzu.yuzu_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Eden Nightly", listOf("dev.eden.eden_nightly"), setOf("switch"), "org.yuzu.yuzu_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Eden Duo", listOf("dev.igawa6.edenduo"), setOf("switch"), "org.yuzu.yuzu_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Lemon", listOf("dev.lemon.lemon_emulator"), setOf("switch"), "dev.lemon.lemon_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Citron", listOf("org.citron.citron_emu"), setOf("switch"), "org.citron.citron_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Sudachi", listOf("org.sudachi.sudachi_emu"), setOf("switch"), "org.sudachi.sudachi_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("Yuzu", listOf("org.yuzu.yuzu_emu", "org.yuzu.yuzu_emu.ea"), setOf("switch"), "org.yuzu.yuzu_emu.activities.EmulationActivity", By.DATA, action = SWITCH),
        App("NetherSX2 / AetherSX2", listOf("xyz.aethersx2.android"), setOf("ps2"), "xyz.aethersx2.android.EmulationActivity", By.TEXT, "bootPath", Intent.ACTION_MAIN),
        App("NetherSX2 Turnip", listOf("xyz.aethersx2.tturnip"), setOf("ps2"), "xyz.aethersx2.android.EmulationActivity", By.TEXT, "bootPath", Intent.ACTION_MAIN),
        App("ARMSX2", listOf("com.armsx2"), setOf("ps2"), "com.armsx2.BootSplashActivity", By.DATA),
        App("ARMSX2 Nightly", listOf("com.armsx2.nightly"), setOf("ps2"), "com.armsx2.BootSplashActivity", By.DATA),
        native,
    )

    /** RetroArch does these well enough to come first when it is here. */
    private val coreFirst = setOf("gb", "gbc", "gba", "nes", "snes", "n64", "mastersystem", "megadrive", "gamegear", "psx",
        "pcengine", "atari2600", "lynx", "ngp", "wonderswan")

    private fun here(context: Context, packages: List<String>): String? = packages.firstOrNull {
        runCatching { context.packageManager.getApplicationInfo(it, 0).enabled }.getOrDefault(false)
    }

    /** The RetroArch that is here, if one is. */
    fun retroArch(context: Context): String? = here(context, RETROARCH)

    /** RetroArch's cores by the names their makers gave them. */
    private val coreNames = mapOf(
        "gambatte" to "Gambatte", "mgba" to "mGBA", "sameboy" to "SameBoy", "gpsp" to "gpSP", "vbam" to "VBA-M",
        "fceumm" to "FCEUmm", "nestopia" to "Nestopia", "mesen" to "Mesen", "snes9x" to "Snes9x", "bsnes" to "bsnes", "mesen-s" to "Mesen-S",
        "mupen64plus_next_gles3" to "Mupen64Plus-Next", "parallel_n64" to "ParaLLEl N64",
        "melondsds" to "melonDS DS", "melonds" to "melonDS", "desmume" to "DeSmuME", "citra" to "Citra", "dolphin" to "Dolphin",
        "genesis_plus_gx" to "Genesis Plus GX", "picodrive" to "PicoDrive", "gearsystem" to "Gearsystem", "flycast" to "Flycast",
        "pcsx_rearmed" to "PCSX ReARMed", "swanstation" to "SwanStation", "mednafen_psx_hw" to "Beetle PSX HW", "play" to "Play!", "ppsspp" to "PPSSPP",
        "mednafen_pce_fast" to "Beetle PCE Fast", "mednafen_pce" to "Beetle PCE", "stella" to "Stella", "handy" to "Handy",
        "mednafen_lynx" to "Beetle Lynx", "mednafen_ngp" to "Beetle NeoPop", "mednafen_wswan" to "Beetle Cygne",
    )

    private fun screen(pkg: String, app: App) = ComponentName(pkg, if ('.' in app.screen) app.screen else "$pkg.${app.screen}")

    /** The installed build of [app] that has the screen games are handed to. */
    private fun ready(context: Context, app: App): String? = app.packages.firstOrNull { pkg ->
        here(context, listOf(pkg)) != null && runCatching { context.packageManager.getActivityInfo(screen(pkg, app), 0).exported }.getOrDefault(false)
    }

    /** Every installed way to play [system], the likeliest first. */
    fun choices(context: Context, system: String): List<Choice> {
        val own = apps.filter { system in it.systems }.mapNotNull { app -> ready(context, app)?.let { Choice(it, app.name, it, app, null) } }
        val cores = here(context, RETROARCH)?.let { pkg ->
            Systems[system]!!.cores.map { Choice("core:$it", "${coreNames[it] ?: it} (RetroArch)", pkg, null, it) }
        }.orEmpty()
        // Where Nano's own emulators are, they are the light ones.
        val nano = Nano.kinds(system).map { Choice("nano:${it.tag}", "${it.title} (Nano)", "", null, null, it) }
        // Its RetroArch comes last: it needs both screens for itself, and FITA's guide has no place beside it.
        val nanoCores = if (Nano.retroArch && here(context, RETROARCH) != null) Systems[system]!!.cores.map { Choice("nano:core:$it", "${coreNames[it] ?: it} (Nano)", here(context, RETROARCH)!!, null, null, Nano.Kind.RETROARCH, it) } else emptyList()
        // FITA's own player comes after what the player chose to install, and is there when nothing is.
        val mine = if (Player.here(context)) Systems[system]!!.cores.map { Choice("fita:$it", "${coreNames[it] ?: it} (Built In)", context.packageName, null, it, player = true) } else emptyList()
        return nano + (if (system in coreFirst) cores + own else own + cores) + mine + nanoCores
    }

    private fun prefs(context: Context) = context.getSharedPreferences("emulators", Context.MODE_PRIVATE)
    fun choose(context: Context, system: String, id: String) = prefs(context).edit().putString(system, id).apply()
    fun chosen(context: Context, system: String): Choice? = choices(context, system).let { all ->
        all.firstOrNull { it.id == prefs(context).getString(system, null) } ?: all.firstOrNull()
    }

    /** Starts the game. Null when it is on its way, else what to tell the player. */
    fun play(activity: Activity, box: Game): String? {
        val game = box.disc(box.first); box.first = 0
        val choice = if (SwitchFiles.native(game.file)) here(activity, native.packages)?.let { Choice(it, native.name, it, native, null) }
                ?: return "This game needs Peanuts Native, which isn't installed."
            else chosen(activity, game.system.id) ?: return "No emulator for ${game.system.name} is installed."
        if (choice.nano != null) {
            if (game.path == null) return "Nano can't reach this folder. Pick ROMs on the device or its card."
            Nano.play(activity, choice.nano, game, choice.nanoCore?.let { "/data/data/${choice.pkg}/cores/${it}_libretro_android.so" }); return null
        }
        if (choice.player) return runCatching { Player.play(activity, choice.core!!, Player.discs(activity, box) ?: game.path ?: return "FITA can't play from this folder. Pick ROMs on the device or its card.") }.fold({ null }, { "FITA couldn't start this game." })
        val intent = if (choice.core != null) retroArch(choice.pkg, choice.core, game.path ?: return "RetroArch can't reach this folder. Pick ROMs on the device or its card.")
            else open(activity, choice.pkg, choice.app!!, game) ?: return "${choice.name} can't reach this folder."
        return try { activity.startActivity(intent); null }
            catch (_: ActivityNotFoundException) { "${choice.name} couldn't start this game." }
            catch (_: SecurityException) { "${choice.name} doesn't let other apps start games." }
    }

    /** Newer Androids turn away a game sent with a file type the app never said
     *  it takes. True when the app asks for the bare address and not a type. */
    private fun takesPlain(context: Context, pkg: String, app: App, game: Game): Boolean {
        fun takes(i: Intent) = runCatching {
            context.packageManager.queryIntentActivities(i.setPackage(pkg), 0).any { it.activityInfo.name == screen(pkg, app).className }
        }.getOrDefault(false)
        return !takes(Intent(app.action).setDataAndType(game.rom, "application/octet-stream")) && takes(Intent(app.action).setData(game.rom))
    }

    private fun open(context: Context, pkg: String, app: App, game: Game): Intent? = Intent(app.action).apply {
        component = screen(pkg, app)
        when (app.by) {
            By.DATA -> if (takesPlain(context, pkg, app, game)) setData(game.rom) else setDataAndType(game.rom, "application/octet-stream")
            By.URI -> putExtra(app.key, game.rom)
            By.TEXT -> putExtra(app.key, game.rom.toString())
            By.PATH -> putExtra(app.key, game.path ?: return null)
        }
        if (app === native && game.path != null) putExtra("game", game.path)
        app.category?.let { addCategory(it) }
        app.extras.forEach { (k, v) -> putExtra(k, v) }
        // Only this one file, and only to this one app.
        clipData = ClipData.newRawUri("game", game.rom)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    private fun retroArch(pkg: String, core: String, path: String): Intent = Intent(Intent.ACTION_MAIN).apply {
        val files = "/storage/emulated/0/Android/data/$pkg/files"
        component = ComponentName(pkg, "com.retroarch.browser.retroactivity.RetroActivityFuture")
        putExtra("ROM", path)
        putExtra("LIBRETRO", "/data/data/$pkg/cores/${core}_libretro_android.so")
        putExtra("CONFIGFILE", "$files/retroarch.cfg")
        putExtra("DATADIR", "/data/data/$pkg")
        putExtra("SDCARD", "/storage/emulated/0")
        putExtra("EXTERNAL", files)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
