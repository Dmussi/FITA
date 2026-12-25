package app.mussi.fita

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.mussi.fita.core.Chatter

/** Cappy's voice (tools/voice/make.py). A word now and then, never while a game runs. */
object Voice {
    /** How much she says: everywhere, in her room alone, or nothing. */
    enum class Mode(val label: String) { ON("On"), ROOM("Her Room"), OFF("Off") }

    enum class Line(vararg val raw: Int) {
        HELLO(R.raw.cappy_hi1, R.raw.cappy_hi2, R.raw.cappy_hi3), GIGGLE(R.raw.cappy_giggle1, R.raw.cappy_giggle2, R.raw.cappy_giggle3),
        EAT(R.raw.cappy_eat1, R.raw.cappy_eat2), BATH(R.raw.cappy_bath), BALL(R.raw.cappy_ball), OOH(R.raw.cappy_ooh), YAY(R.raw.cappy_yay1, R.raw.cappy_yay2),
        YAWN(R.raw.cappy_yawn), AWAKE(R.raw.cappy_awake), DONE(R.raw.cappy_done), CHOOF(R.raw.cappy_choof),
    }

    private var mode = Mode.OFF
    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private val hand = Handler(Looper.getMainLooper())
    private val chatter = Chatter()

    fun mode(c: Context) = Mode.entries[c.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("voice", 0).coerceIn(Mode.entries.indices)]
    fun mode(c: Context, m: Mode) { c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putInt("voice", m.ordinal).apply(); on(c) }

    /** As the player chose. With FITA's sounds off she is quiet too. */
    fun on(c: Context) {
        mode = if (Look.sounds(c)) mode(c) else Mode.OFF
        if (mode == Mode.OFF) { hand.removeCallbacksAndMessages(null); pool?.release(); pool = null; ids.clear(); return }
        if (pool != null) return
        pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            .also { p -> for (l in Line.entries) for (r in l.raw) ids[r] = p.load(c.applicationContext, r, 1) }
    }

    /** Main thread. [room]: said in her own room. [after] milliseconds from now, if FITA is still in front. */
    fun say(line: Line, after: Long = 0, room: Boolean = false) {
        if (mode == Mode.OFF || mode == Mode.ROOM && !room) return
        if (after > 0) { hand.postDelayed({ say(line, 0, room) }, after); return }
        val p = pool ?: return
        if (Store.front == null) return
        val n = chatter.next(line.name, line.raw.size, SystemClock.uptimeMillis()) ?: return
        ids[line.raw[n]]?.let { p.play(it, .85f, .85f, 1, 0, 1f) }
    }

    /** The cartridge is in. She says it one time in ten, so it stays a surprise. */
    fun choof() { if (chatter.rarely(10)) say(Line.CHOOF, 120) }
}
