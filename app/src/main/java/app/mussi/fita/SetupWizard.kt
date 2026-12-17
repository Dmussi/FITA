package app.mussi.fita

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * First-run setup as one checklist (Diego 2026-12-17, after JUMP's and
 * NeoStation's): each step a card that turns green with a tick once done,
 * the next step's button the one lit, all on one scrolling page. The
 * companion screen meanwhile shows FITA's name and the library as it is
 * found. Steps: the ROMs folder; the games found, by system; artwork
 * (ES-DE's downloaded_media, a download, or later); the emulators found;
 * the companion screen when there is one. Start > Library & folders >
 * Setup wizard opens it again.
 */
class SetupWizard(private val shelf:ShelfActivity) :
    Dialog(shelf, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val prefs = shelf.getSharedPreferences("shelf", 0)
    private val mint = 0xff6cfad0.toInt()
    private val green = 0xff5ee07a.toInt()
    private val amber = 0xffe8b04a.toInt()
    private val paper = 0xfff6f7ff.toInt()
    private val muted = 0xffb1b7cd.toInt()
    private val card = 0xff2a2e45.toInt()
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private lateinit var column:LinearLayout
    private var firstFocus:View? = null
    private fun dp(v:Int) = (v * context.resources.displayMetrics.density + .5f).toInt()

    override fun onCreate(state:android.os.Bundle?) {
        super.onCreate(state)
        window?.setBackgroundDrawable(GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xff20263a.toInt(), 0xff0e1220.toInt())))
        column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(18), dp(28), dp(28))
        }
        setContentView(ScrollView(context).apply {
            isFillViewport = true
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        refresh()
    }

    /** Again whenever something changes: a folder chosen, a scan done. */
    fun refresh() {
        if(!::column.isInitialized) return
        val focused = currentFocus?.tag
        column.removeAllViews()
        firstFocus = null
        val items = shelf.shelf.items
        val reading = shelf.shelf.message.startsWith("Reading")
        val roms = prefs.getString("roms", null)
        val media = prefs.getString("media", null)
        val art = prefs.getString("artChoice", null)

        column.addView(text("FITA", 34f, paper, bold).apply { letterSpacing = .18f })
        column.addView(text("Set up your shelf. Each step ticks green when it's done.", 15f, muted, null).apply {
            setPadding(0, dp(2), 0, dp(10))
        })

        // 1. The ROMs folder.
        step(roms != null, if(roms != null) path(roms) else "Your ROMs folder",
            if(roms != null) null else "The folder with a subfolder per system: gba, snes, psx…") {
            button(if(roms != null) "Choose another folder" else "Choose folder", roms == null, "roms") {
                shelf.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 100)
            }
        }

        // 2. The games found.
        if(roms != null) {
            val found = items.isNotEmpty()
            step(found, when {
                reading -> "Reading your library…"
                found -> "Found ${items.size} games"
                else -> "No games found"
            }, when {
                reading -> null
                found -> null
                else -> "FITA looks for system folders (gba, snes, psx…) inside the folder you chose."
            }) {
                if(found) addView(chips(items.groupingBy { it.system }.eachCount()))
            }
        }

        // 3. Artwork.
        if(items.isNotEmpty()) {
            val done = media != null || art != null
            step(done, when {
                media != null -> "Art: ES-DE downloaded_media"
                art == "download" -> "Art: downloading"
                art == "later" -> "Art: later"
                else -> "Box art"
            }, if(done) null else "Use ES-DE's downloaded_media folder, or download covers.") {
                button("Use existing folder", !done, "media") {
                    shelf.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 101)
                }
                button("Download", false, "download") {
                    prefs.edit().putString("artChoice", "download").apply()
                    shelf.downloadArtwork()
                    refresh()
                }
                if(!done) button("Later", false, "later") {
                    prefs.edit().putString("artChoice", "later").apply(); refresh()
                }
            }
        }

        // 4. Emulators.
        if(items.isNotEmpty()) {
            val found = shelf.emulatorsFound()
            step(found.isNotEmpty(), if(found.isNotEmpty()) "Emulators: " + found.joinToString(", ") else "No emulators found",
                if(found.isNotEmpty()) null else "Install RetroArch or a standalone emulator to play.") {
                button("Get emulators", found.isEmpty(), "apps") { AppStore.openWindow(shelf) { refresh() } }
            }
        }

        // 5. The companion screen, on a two-screen handheld.
        if(items.isNotEmpty() && shelf.hasSecondScreen()) {
            val on = shelf.companionOn()
            step(on, if(on) "Companion screen: on" else "Companion screen: off",
                "Box art, details and stats for the game you're on, on the other screen.") {
                button(if(on) "Turn off" else "Turn on", false, "companion") {
                    shelf.toggleCompanion(); column.postDelayed({ refresh() }, 300)
                }
            }
        }

        // Done.
        if(items.isNotEmpty()) {
            column.addView(View(context), LinearLayout.LayoutParams(1, dp(8)))
            button("Start playing", true, "done", column) {
                prefs.edit().putBoolean("setupDone", true).apply()
                dismiss()
            }
        }

        // The companion screen: FITA and the library as it's found.
        CompanionActivity.setup = if(items.isEmpty()) (if(reading) "Reading your library…" else "Setting up")
            else "${items.size} games · ${items.map { it.system }.distinct().size} systems"
        CompanionActivity.listener?.invoke(CompanionActivity.current)

        // The focus stays where it was, or goes to the step to do next.
        column.post {
            val again = focused?.let { column.findViewWithTag<View>(it) }
            (again ?: firstFocus ?: column.findViewWithTag("done"))?.requestFocus()
        }
    }

    /** "content://…/tree/AA79-826B%3AROMs" → "/storage/AA79-826B/ROMs". */
    private fun path(tree:String):String {
        val id = runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(tree)) }.getOrNull() ?: return tree
        val volume = id.substringBefore(':')
        val rest = id.substringAfter(':', "")
        val base = if(volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return if(rest.isEmpty()) base else "$base/$rest"
    }

    private fun step(done:Boolean, title:String, detail:String?, body:LinearLayout.() -> Unit) {
        val tick = text(if(done) "✓" else "", 16f, Color.WHITE, bold).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if(done) setColor(green) else { setColor(Color.TRANSPARENT); setStroke(dp(2), muted) }
            }
        }
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(tick, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(text(title, 17f, if(done && title.startsWith("Found")) green else paper, bold),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(card); cornerRadius = dp(16).toFloat() }
            addView(head)
            if(detail != null) addView(text(detail, 14f, muted, null).apply { setPadding(dp(40), dp(4), 0, 0) })
            body()
        }
        column.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
    }

    /** A wide button; the lit one is the step to do next and takes the focus. */
    private fun LinearLayout.button(label:String, lit:Boolean, tag:String, action:() -> Unit) =
        button(label, lit, tag, this, action)

    private fun button(label:String, lit:Boolean, tag:String, into:LinearLayout, action:() -> Unit) {
        val view = text(label, 16f, if(lit) 0xff1d1606.toInt() else paper, bold).apply {
            this.tag = tag
            isFocusable = true
            isClickable = true
            setPadding(dp(16), dp(12), dp(16), dp(12))
            fun paint(focused:Boolean) {
                background = GradientDrawable().apply {
                    setColor(if(lit) amber else 0xff383d58.toInt())
                    cornerRadius = dp(12).toFloat()
                    if(focused) setStroke(dp(3), mint)
                }
            }
            paint(false)
            setOnFocusChangeListener { _, has -> paint(has) }
            setOnClickListener { action() }
        }
        if(lit && firstFocus == null) firstFocus = view
        into.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
    }

    /** "GBA 153   SNES 326 …", wrapping. */
    private fun chips(counts:Map<String, Int>):View = text(
        counts.entries.sortedBy { it.key }.joinToString("    ") { (system, n) -> "${short(system)} $n" },
        14f, paper, bold).apply { setPadding(dp(40), dp(8), 0, 0); setLineSpacing(dp(4).toFloat(), 1f) }

    private fun short(system:String) = when(system) {
        "megadrive", "genesis" -> "MD"; "mastersystem" -> "SMS"; "gamegear" -> "GG"; "atari2600" -> "2600"
        "pcengine" -> "PCE"; "pcenginecd" -> "PCECD"; "segacd" -> "SCD"; "neogeo" -> "NEO"; "n3ds" -> "3DS"
        "switch" -> "SWITCH"; "psx" -> "PS1"; else -> system.uppercase()
    }

    private fun text(s:String, size:Float, colour:Int, face:Typeface?) = TextView(context).apply {
        text = s; textSize = size; setTextColor(colour); if(face != null) typeface = face
    }
}
