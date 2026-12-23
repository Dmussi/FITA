package app.mussi.fita

import android.app.Activity
import android.app.Dialog
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Android's notifications, once the player lets FITA see them. Shown, never kept. */
class Notes : NotificationListenerService() {
    class Note(val key: String, val app: String, val title: String, val text: String, val clear: Boolean, val open: PendingIntent?)

    override fun onListenerConnected() { up = this; tell() }
    override fun onListenerDisconnected() { if (up === this) up = null; tell() }
    override fun onNotificationPosted(n: StatusBarNotification?) = tell()
    override fun onNotificationRemoved(n: StatusBarNotification?) = tell()

    companion object {
        @Volatile private var up: Notes? = null
        /** Main thread. */
        var onChange: (() -> Unit)? = null
        private fun tell() { Handler(Looper.getMainLooper()).post { onChange?.invoke() } }

        fun allowed(context: Context) = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(context, Notes::class.java))
        fun clear(note: Note) { runCatching { up?.cancelNotification(note.key) } }
        fun all(context: Context): List<Note> = runCatching { up?.activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
            .filter { it.packageName != context.packageName && !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .sortedByDescending { it.postTime }.mapNotNull { n ->
                val x = n.notification.extras
                val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(); val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null
                val app = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(n.packageName, 0)).toString() } }.getOrDefault(n.packageName)
                Note(n.key, app, title.ifBlank { app }, text, n.isClearable, n.notification.contentIntent)
            }
    }
}

/** What Android's own panel does, without leaving FITA. L3 opens it. */
class QuickPanel(private val activity: Activity, private val second: SecondScreen) : Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar) {
    private val dp = { v: Int -> Glass.dp(activity, v) }
    private val held = Held()
    private val audio = activity.getSystemService(AudioManager::class.java)
    private val rules = activity.getSystemService(NotificationManager::class.java)
    private val tick = Handler(Looper.getMainLooper())

    private inner class Tile(val glyph: Glyph, val name: String, val press: () -> Unit) {
        val picture = GlyphView(activity, glyph)
        val state = Glass.text(activity, 12f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) }
        val view = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(11), dp(4), dp(10))
            addView(picture, LinearLayout.LayoutParams(dp(28), dp(28)).apply { bottomMargin = dp(7) })
            addView(Glass.text(activity, 13f).apply { text = name; gravity = Gravity.CENTER; maxLines = 1 }); addView(state)
        }
        fun set(on: Boolean, says: String, glyph: Glyph = this.glyph) { picture.set(glyph, if (on) Glass.MINT else Glass.INK); state.text = says; state.setTextColor(if (on) Glass.MINT else Glass.MUTED) }
    }

    private inner class Bar(val low: Glyph, val high: Glyph, val read: () -> Float, val write: (Float) -> Unit) : View(activity) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        private val left get() = dp(44).toFloat(); private val right get() = width - dp(44).toFloat()
        override fun onDraw(c: Canvas) {
            val s = dp(24).toFloat(); val y = height / 2f; val t = dp(5).toFloat(); val x = left + (right - left) * read().coerceIn(0f, 1f)
            Glyphs.draw(c, low, dp(10).toFloat(), y - s / 2, s, Glass.MUTED); Glyphs.draw(c, high, width - dp(10) - s, y - s / 2, s, Glass.MUTED)
            pen.color = Color.argb(60, 255, 255, 255); c.drawRoundRect(left, y - t / 2, right, y + t / 2, t, t, pen)
            pen.color = Glass.MINT; c.drawRoundRect(left, y - t / 2, x, y + t / 2, t, t, pen); c.drawCircle(x, y, dp(9).toFloat(), pen)
        }
        fun nudge(by: Int) { write(((read() * 20).roundToInt() + by).coerceIn(0, 20) / 20f); invalidate() }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
            write(((e.x - left) / (right - left)).coerceIn(0f, 1f)); invalidate(); return true
        }
    }

    private val tiles = listOfNotNull(
        // Android lets an app show these, not switch them.
        Tile(Glyph.WIFI, "Wi-Fi") { go(if (android.os.Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS) },
        Tile(Glyph.BLUETOOTH, "Bluetooth") { go(Settings.ACTION_BLUETOOTH_SETTINGS) },
        Tile(Glyph.QUIET, "Quiet") { quiet() },
        if (second.other() != null) Tile(Glyph.SCREENS, "Second Screen") { second.on = !second.on } else null,
        Tile(Glyph.GEAR, "Settings") { go(Settings.ACTION_SETTINGS) },
    )
    private val bars = listOf(Bar(Glyph.SUN_LOW, Glyph.SUN_HIGH, ::brightness, ::brightness), Bar(Glyph.SOUND_LOW, Glyph.SOUND_HIGH, ::volume, ::volume))
    private val clock = Glass.text(activity, 26f, bold = true)
    private val battery = Glass.text(activity, 14f, Glass.MUTED)
    private val cell = GlyphView(activity, Glyph.BATTERY)
    private val says = Glass.text(activity, 13f, Glass.MUTED).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(6), dp(8), dp(6)) }
    private val notes = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity).apply { isFocusable = false; isVerticalScrollBarEnabled = false; addView(notes) }
    private var cards: List<Pair<View, Notes.Note?>> = emptyList()
    /** The row lit: 0 the tiles, then each bar, then each note. And the tile lit in its row. */
    private var row = 0
    private var tile = 0

    init {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = Glass.panel(activity); setPadding(dp(16), dp(16), dp(16), dp(12))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(6), dp(10))
                addView(clock, LinearLayout.LayoutParams(0, -2, 1f)); addView(cell, LinearLayout.LayoutParams(dp(26), dp(26)).apply { rightMargin = dp(6) }); addView(battery)
            })
            addView(LinearLayout(activity).apply { for ((i, t) in tiles.withIndex()) { addView(t.view, LinearLayout.LayoutParams(0, -2, 1f)); t.view.setOnClickListener { row = 0; tile = i; t.press(); refresh() } } })
            for (b in bars) addView(b, LinearLayout.LayoutParams(-1, dp(46)))
            addView(says)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(column)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setDimAmount(.45f)
            setGravity(Gravity.TOP or Gravity.END)
            val m = activity.resources.displayMetrics
            setLayout(minOf(dp(460), m.widthPixels - dp(16)), m.heightPixels - dp(20))
            attributes = attributes.apply { x = dp(10); y = dp(10) }
        }
        setCanceledOnTouchOutside(true)
        Notes.onChange = { fill() }
        setOnDismissListener { Notes.onChange = null; tick.removeCallbacksAndMessages(null) }
        fill()
        object : Runnable { override fun run() { refresh(); tick.postDelayed(this, 1000) } }.run()
    }

    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) { fill(); refresh() } }

    private fun go(what: String, about: Uri? = null) { runCatching { activity.startActivity(Intent(what, about)) }.onFailure { says.text = "This device has no page for that." } }
    private fun global(name: String) = Settings.Global.getInt(activity.contentResolver, name, 0) != 0
    private fun isQuiet() = rules.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    private fun quiet() {
        if (!rules.isNotificationPolicyAccessGranted) { says.text = "Allow FITA to use Do Not Disturb, then come back."; go(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS); return }
        val was = isQuiet()
        rules.setInterruptionFilter(if (was) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        // Newer Androids let an app end only the quiet it began itself.
        if (was) tick.postDelayed({ if (isShowing && isQuiet()) go("android.settings.ZEN_MODE_SETTINGS") }, 500)
    }

    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
    private fun volume(to: Float) { runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (to * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0) } }

    private fun brightness(): Float = activity.window.attributes.screenBrightness.takeIf { it >= 0 && !Settings.System.canWrite(activity) }
        ?: (Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
    private fun brightness(to: Float) {
        val v = to.coerceIn(.02f, 1f)
        if (Settings.System.canWrite(activity)) runCatching {
            Settings.System.putInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).roundToInt())
        } else {
            // Without leave to change Android's, FITA's own window gets darker.
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = v }
            window?.apply { attributes = attributes.apply { screenBrightness = v } }
        }
    }

    private fun refresh() {
        clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { b ->
            val part = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1).toFloat()
            val fed = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            cell.set(Glyph.BATTERY, if (fed) Glass.MINT else Glass.INK, part); battery.text = "${(part * 100).roundToInt()}%" + if (fed) "  charging" else ""
        }
        for (t in tiles) when (t.glyph) {
            Glyph.WIFI -> global(Settings.Global.WIFI_ON).let { t.set(it, if (it) "On" else "Off", if (it) Glyph.WIFI else Glyph.WIFI_OFF) }
            Glyph.BLUETOOTH -> global(Settings.Global.BLUETOOTH_ON).let { t.set(it, if (it) "On" else "Off") }
            Glyph.QUIET -> isQuiet().let { t.set(it, if (it) "On" else "Off") }
            Glyph.SCREENS -> second.on.let { t.set(it, if (it) "On" else "Off") }
            else -> t.set(false, "Android")
        }
        bars.forEach { it.invalidate() }
        paint()
    }

    private fun fill() {
        notes.removeAllViews()
        val seen = Notes.allowed(activity)
        val all: List<Notes.Note?> = if (!seen) listOf(null) else Notes.all(activity).take(30)
        cards = all.map { n ->
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10))
                addView(Glass.text(activity, 15f, bold = true).apply { text = n?.title ?: "See your notifications here"; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(Glass.text(activity, 13f, Glass.MUTED).apply { text = if (n == null) "Allow FITA to read them" else listOf(n.app, n.text).filter { it.isNotBlank() }.joinToString("  ·  "); setPadding(0, dp(4), 0, 0); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                setOnClickListener { open(n) }
            } to n
        }
        for ((v, _) in cards) notes.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        if (cards.isEmpty()) notes.addView(Glass.text(activity, 14f, Glass.MUTED).apply { text = "No notifications"; gravity = Gravity.CENTER; setPadding(0, dp(18), 0, 0) })
        row = row.coerceAtMost(bars.size + cards.size)
        paint()
    }

    private fun open(n: Notes.Note?) {
        if (n == null) go("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
        else if (n.open != null && runCatching { n.open.send() }.isSuccess) dismiss()
    }

    private fun paint() {
        for ((i, t) in tiles.withIndex()) t.view.background = Glass.pill(activity, row == 0 && i == tile)
        for ((i, b) in bars.withIndex()) b.background = Glass.pill(activity, row == i + 1)
        for ((i, c) in cards.withIndex()) { val on = row == bars.size + 1 + i; c.first.background = Glass.pill(activity, on) }
        says.text = when {
            row == 1 && !Settings.System.canWrite(activity) -> "◀ ▶  FITA's screen only     A  Allow everywhere"
            row in 1..bars.size -> "◀ ▶  Change"
            row > bars.size -> cards.getOrNull(row - bars.size - 1)?.second?.let { "A  Open" + if (it.clear) "     X  Clear" else "" } ?: "A  Allow"
            else -> "A  Choose     B  Close"
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(e)
        if (held.not(e)) return true
        val down = e.action == KeyEvent.ACTION_DOWN; val first = down && e.repeatCount == 0
        fun side(by: Int) { if (row == 0) tile = (tile + by).coerceIn(tiles.indices) else bars.getOrNull(row - 1)?.nudge(by) }
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) row = maxOf(0, row - 1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) row = minOf(bars.size + cards.size, row + 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) side(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) side(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) {
                if (row == 0) { tiles[tile].press(); refresh(); return true }
                else if (row == 1 && !Settings.System.canWrite(activity)) go(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${activity.packageName}"))
                else if (row > bars.size) cards.getOrNull(row - bars.size - 1)?.let { open(it.second) }
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (first) cards.getOrNull(row - bars.size - 1)?.second?.let { if (it.clear) Notes.clear(it) }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_THUMBL -> { if (!down) dismiss(); return true }
            else -> return true
        }
        if (down) { paint(); cards.getOrNull(row - bars.size - 1)?.first?.let { v -> scroll.post { scroll.smoothScrollTo(0, v.top - (scroll.height - v.height) / 2) } } }
        return true
    }
}
