package app.mussi.fita

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/** Talks to the RetroArch that runs on this device, when the player has turned on its Network Commands. */
object Commands {
    /** RetroArch's own, or the one of FITA's player. */
    @Volatile var target = 55355
    private val line = Executors.newSingleThreadExecutor()
    private val here get() = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private fun DatagramSocket.say(s: String) { val b = s.toByteArray(); send(DatagramPacket(b, b.size, here, target)) }

    /** One after the other, with a little time between. */
    fun send(vararg all: String) = send(180, all.toList())
    fun send(gap: Long, all: List<String>) = line.execute { runCatching { DatagramSocket().use { s -> all.forEachIndexed { n, c -> if (n > 0) Thread.sleep(gap); s.say(c) } } } }

    /** Once the game goes on again: it does nothing while it is held. */
    fun later(all: List<String>) { line.execute { Thread.sleep(500) }; send(180, all) }

    /** What was wrong when nothing was heard. */
    @Volatile var why = ""
    /** What RetroArch says it is doing, or null when it doesn't listen. */
    fun status(ask: String = "GET_STATUS", wait: Int = 500, then: (String?) -> Unit) = line.execute {
        val r = runCatching { DatagramSocket().use { s -> s.soTimeout = wait; s.say(ask); val p = DatagramPacket(ByteArray(8192), 8192); s.receive(p); String(p.data, 0, p.length, Charsets.UTF_8).trim() } }
        r.exceptionOrNull()?.let { why = it.javaClass.simpleName + (it.message?.let { m -> ": $m" } ?: "") }
        then(r.getOrNull())
    }
}

/** The page beside a RetroArch game: what one would open its menu for. */
@SuppressLint("ViewConstructor")
class ControlsView(context: Context) : LinearLayout(context) {
    private val dp = { v: Int -> Glass.dp(context, v) }
    private val keys = LinearLayout(context).apply { orientation = VERTICAL }
    private val help = Glass.text(context, 16f, Glass.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f); setPadding(dp(16), dp(8), dp(16), dp(8)); visibility = View.GONE }
    private lateinit var pause: TextView
    private var paused = false
    private var misses = 0
    /** Asked again and again while it can be seen: RetroArch takes a moment to come up, and the player can pause with its own buttons. */
    private val ask = object : Runnable {
        override fun run() {
            Commands.status { s -> post { if (isAttachedToWindow && isShown) { heard(s) } } }
            postDelayed(this, 2000)
        }
    }

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER
        fun row(vararg all: View) = keys.addView(LinearLayout(context).apply { for (v in all) addView(v, LayoutParams(0, -1, 1f).apply { setMargins(dp(5), dp(4), dp(5), dp(4)) }) }, LayoutParams(-1, dp(64)))
        pause = key("Pause") { Commands.send("PAUSE_TOGGLE"); mark(!paused) }
        row(pause, key("Fast Forward") { Commands.send("FAST_FORWARD") })
        row(key("Save State") { Commands.send("SAVE_STATE") }, sure("Load State") { Commands.send("LOAD_STATE") })
        row(key("Slot  −") { Commands.send("STATE_SLOT_MINUS") }, key("Slot  +") { Commands.send("STATE_SLOT_PLUS") })
        row(key("Screenshot") { Commands.send("SCREENSHOT") }, key("RetroArch Menu") { Commands.send("MENU_TOGGLE") })
        // RetroArch asks for a second press itself, unless told not to, and a slow device can miss one. What comes after the end nothing hears.
        row(sure("Restart Game") { Commands.send("RESET") }, sure("Quit Game") { Commands.send("QUIT", "QUIT", "QUIT") })
        addView(keys, LayoutParams(-1, -2)); addView(help, LayoutParams(-1, -2))
    }

    /** Every row is seen, also on a low screen. */
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) { val each = (MeasureSpec.getSize(h) / keys.childCount).coerceIn(dp(34), dp(64)); for (i in 0 until keys.childCount) keys.getChildAt(i).layoutParams.height = each }
        super.onMeasure(w, h)
    }

    private fun plate(lit: Boolean) = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(android.graphics.Color.argb(if (lit) 84 else 30, 255, 255, 255)); setStroke(maxOf(1, dp(1)), android.graphics.Color.argb(if (lit) 150 else 50, 255, 255, 255)) }
    private fun key(says: String, does: (TextView) -> Unit) = Glass.text(context, 16f, bold = true).apply {
        text = says; gravity = Gravity.CENTER; maxLines = 1; background = plate(false); isFocusable = false
        setOnClickListener { alpha = .5f; animate().alpha(1f).setDuration(220).start(); does(this) }
    }
    /** What can cost the player something takes two taps. */
    private fun sure(says: String, does: () -> Unit): TextView {
        val back = arrayOfNulls<Runnable>(1)
        return key(says) { v ->
            val open = back[0]
            if (open != null) { v.removeCallbacks(open); open.run(); does() }
            else { v.text = "Tap Again"; v.background = plate(true); back[0] = Runnable { back[0] = null; v.text = says; v.background = plate(false) }.also { v.postDelayed(it, 2500) } }
        }
    }

    private fun mark(now: Boolean) { paused = now; pause.text = if (now) "Go On" else "Pause"; pause.background = plate(now) }

    private fun heard(s: String?) {
        if (s != null) { misses = 0; mark("PAUSED" in s) } else misses++
        // Not at the first silence: the game may still be starting.
        val deaf = misses >= 3
        if (misses == 3) Record.note("The game doesn't answer on ${Commands.target}: ${Commands.why}")
        keys.visibility = if (deaf) View.GONE else View.VISIBLE; help.visibility = if (deaf) View.VISIBLE else View.GONE
        help.text = if (Commands.target == Player.PORT) "The game doesn't answer FITA." else "RetroArch isn't listening to FITA.\n\nRetroArch 1.22.2 and older can't do this on Android, even with the switch on. It needs a newer RetroArch: today that is the nightly version from retroarch.com. The emulators marked Built In can do it already.\n\nThen turn on Settings > Network > Network Commands, with port 55355, and close RetroArch once."
    }

    fun show(on: Boolean) { removeCallbacks(ask); visibility = if (on) View.VISIBLE else View.GONE; if (on) { misses = 0; keys.visibility = View.VISIBLE; help.visibility = View.GONE; post(ask) } }
    override fun onDetachedFromWindow() { removeCallbacks(ask); super.onDetachedFromWindow() }

    companion object {
        /** A game is on in RetroArch, and FITA is beside it. */
        var wanted = false
    }
}
