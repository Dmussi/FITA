package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mussi.fita.core.PixelType
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.min

/** Draws Cappy with her board: a name, the date and the time, before the player's own shelf. */
private class Sign(private val context: Context, private val shelf: Bitmap) {
    private val capy = BitmapFactory.decodeResource(context.resources, R.drawable.capy_sign, BitmapFactory.Options().apply { inScaled = false })!!
    /** The shelf, far out of focus. */
    private val soft = Bitmap.createScaledBitmap(shelf, 160, 90, true).let { Bitmap.createScaledBitmap(it, 28, 16, true) }.let { Bitmap.createScaledBitmap(it, 224, 128, true) }
    private val fine = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(64, 20, 4); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    /** Squares stay squares. */
    private val hard = Paint().apply { isFilterBitmap = false }

    private fun cover(c: Canvas, b: Bitmap, w: Float, h: Float) {
        val k = maxOf(w / b.width, h / b.height); val x = (w - b.width * k) / 2; val y = (h - b.height * k) / 2
        c.drawBitmap(b, null, RectF(x, y, x + b.width * k, y + b.height * k), fine)
    }

    /** One line in squares, as large as fits, its middle at [y]. Names in other writings get Android's own letters. */
    private fun line(c: Canvas, s: String, x: Float, y: Float, wide: Float, tall: Float) {
        val rows = PixelType.write(s)
        if (rows == null) {
            ink.textSize = tall * 1.3f; val w = ink.measureText(s); if (w > wide) ink.textSize *= wide / w
            c.drawText(s, x, y - (ink.ascent() + ink.descent()) / 2, ink); return
        }
        val many = rows[0].size; val one = min(wide / many, tall / PixelType.LETTER)
        val b = Bitmap.createBitmap(many, rows.size, Bitmap.Config.ARGB_8888)
        for (r in rows.indices) for (i in 0 until many) if (rows[r][i]) b.setPixel(i, r, ink.color)
        val left = x - many * one / 2; val top = y - (PixelType.ABOVE + PixelType.LETTER / 2f) * one
        c.drawBitmap(b, null, RectF(left, top, left + many * one, top + rows.size * one), hard); b.recycle()
    }

    /** [aside]: she stands to the right, and the shelf can be seen. */
    fun draw(c: Canvas, w: Float, h: Float, name: String, at: LocalDateTime, aside: Boolean) {
        cover(c, if (aside) shelf else soft, w, h)
        if (!aside) c.drawColor(0x38000000)
        val k = min(h * .97f / capy.height, w * (if (aside) .52f else .94f) / capy.width)
        val x = if (aside) w - capy.width * k - w * .015f else (w - capy.width * k) / 2; val y = h - capy.height * k - h * .012f
        c.drawBitmap(capy, null, RectF(x, y, x + capy.width * k, y + capy.height * k), fine)
        // On the paper of her board, in the picture's own pixels. Her hands are beside the name.
        fun put(t: String, at: Float, wide: Float, tall: Float) = line(c, t, x + 510f * k, y + at * k, wide * k, tall * k)
        put(name, 694f, 640f, 116f)
        put(at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)), 836f, 716f, 50f)
        put(android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date.from(at.atZone(java.time.ZoneId.systemDefault()).toInstant())), 910f, 716f, 50f)
    }

    fun picture(w: Int, h: Int, name: String, aside: Boolean): Bitmap {
        val wide = maxOf(w, 1920); val b = Bitmap.createBitmap(wide, wide * h / w, Bitmap.Config.ARGB_8888)
        draw(Canvas(b), b.width.toFloat(), b.height.toFloat(), name, LocalDateTime.now(), aside); return b
    }
}

/**
 * Cappy holds up the player's name with today's date and the time, over the
 * whole screen: to share as a picture, or to take a photo of the device with.
 */
class SignWindow(private val activity: Activity, shelf: Bitmap, private val name: String, private val say: (String) -> Unit, private val rename: () -> Unit) :
    GlassDialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
    private val prefs = activity.getSharedPreferences("fita", Context.MODE_PRIVATE)
    private val sign = Sign(activity, shelf)
    private var aside = prefs.getBoolean("sign aside", false)
    private var working = false
    private val view = object : View(activity) {
        override fun onDraw(c: Canvas) = sign.draw(c, width.toFloat(), height.toFloat(), name, LocalDateTime.now(), aside)
        // The clock on the board goes on.
        val tick = object : Runnable { override fun run() { invalidate(); postDelayed(this, 1000) } }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(tick, 1000) }
        override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }
    }
    private val row = LinearLayout(activity)
    private val hide = Runnable { row.animate().alpha(0f).setDuration(400).withEndAction { row.visibility = View.INVISIBLE }.start() }

    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        window?.apply { setBackgroundDrawable(ColorDrawable(Color.BLACK)); addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        row.apply {
            gravity = Gravity.CENTER; background = Glass.panel(activity, 18); setPadding(dp(4), dp(4), dp(4), dp(4))
            for ((says, does) in listOf<Pair<String, () -> Unit>>("A  Share" to { keep(true) }, "Y  Save" to { keep(false) }, "X  Name" to { again() }, "R1  Move Her" to { move() }, "B  Back" to { dismiss() }))
                addView(Glass.text(activity, 13f).apply { text = says; maxLines = 1; setPadding(dp(11), dp(8), dp(11), dp(8)); isFocusable = false; setOnClickListener { does(); if (isShowing) awake() } })
        }
        @SuppressLint("ClickableViewAccessibility")
        view.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) awake(); true }
        setContentView(FrameLayout(activity).apply {
            addView(view, FrameLayout.LayoutParams(-1, -1))
            addView(row, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(10) })
        })
        setOnDismissListener { row.removeCallbacks(hide) }
        awake()
    }

    /** The buttons are out of the way for who takes a photo of the screen. */
    private fun awake() { row.removeCallbacks(hide); row.animate().cancel(); row.visibility = View.VISIBLE; row.alpha = 1f; row.postDelayed(hide, 5000) }
    private fun move() { aside = !aside; prefs.edit().putBoolean("sign aside", aside).apply(); view.invalidate() }
    private fun again() { dismiss(); rename() }

    /** Into the device's own pictures, and from there to whoever the player chooses. */
    private fun keep(share: Boolean) {
        if (working || view.width == 0) return
        if (Build.VERSION.SDK_INT < 29 && activity.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 77); say("Android asks first. Then press it again."); return
        }
        working = true; val w = view.width; val h = view.height; val beside = aside
        kotlin.concurrent.thread(isDaemon = true, name = "fita-sign") {
            val at = runCatching { save(sign.picture(w, h, name, beside)) }.onFailure { android.util.Log.w("FITA", "Picture", it) }.getOrNull()
            activity.runOnUiThread {
                working = false
                if (activity.isDestroyed) return@runOnUiThread
                if (at == null) say("The picture couldn't be saved.")
                else if (!share) say("Saved in your pictures, in the folder FITA.")
                else runCatching {
                    val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, at).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("FITA", at) }
                    activity.startActivity(Intent.createChooser(send, "Share the picture"))
                }.onFailure { say("Saved in your pictures. No app here can share it.") }
            }
        }
    }

    private fun save(b: Bitmap): Uri {
        val files = activity.contentResolver
        val about = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "FITA " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss")) + ".jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/FITA"); put(MediaStore.Images.Media.IS_PENDING, 1) }
        }
        val at = files.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, about)!!
        try {
            check(files.openOutputStream(at)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 93, it) })
            if (Build.VERSION.SDK_INT >= 29) files.update(at, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { runCatching { files.delete(at, null, null) }; throw e }
        return at
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean {
        if (first) awake()
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!down) keep(true)
            KeyEvent.KEYCODE_BUTTON_Y -> if (!down) keep(false)
            KeyEvent.KEYCODE_BUTTON_X -> if (!down) again()
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) move()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> if (!down) dismiss()
            else -> return false
        }
        return true
    }
}
