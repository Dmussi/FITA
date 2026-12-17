package app.mussi.fita

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * A game's screenshots, ported from D-Slot (ScreenshotGallery): pictures in
 * the handheld's screenshot folders (Android's, RetroArch's, an
 * emulator's) taken while the game played from FITA (PlayLog). Start >
 * Game & emulators > Screenshots. Left and right turn, B closes.
 */
object Screenshots {
    const val REQUEST = 7351
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "fita-screenshots").apply { isDaemon = true } }

    val permission:String get() =
        if(Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(activity:Activity) = activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** The game's screenshots, newest first. Off the main thread. */
    fun find(activity:Activity, game:String):List<Uri> {
        if(!allowed(activity)) return emptyList()
        val sessions = PlayLog.all(activity.filesDir).filter { it.game == game }
        if(sessions.isEmpty()) return emptyList()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED)
        val selection = "(${MediaStore.Images.Media.DATE_ADDED} >= ?) AND " +
            "(LOWER(${MediaStore.Images.Media.RELATIVE_PATH}) LIKE '%screenshot%')"
        val from = sessions.minOf { it.start } / 1000
        val out = ArrayList<Pair<Long, Uri>>()
        activity.contentResolver.query(collection, projection, selection, arrayOf(from.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val taken = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val added = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            while(c.moveToNext()) {
                val at = c.getLong(taken).takeIf { it > 0 } ?: (c.getLong(added) * 1000)
                if(PlayLog.gameAt(sessions, at) == game) out.add(at to ContentUris.withAppendedId(collection, c.getLong(id)))
            }
        }
        return out.sortedByDescending { it.first }.map { it.second }
    }

    /** Asks for leave once, then finds and shows the game's pictures. */
    fun open(activity:Activity, title:String, game:String, say:(String)->Unit) {
        if(!allowed(activity)) {
            activity.requestPermissions(arrayOf(permission), REQUEST)
            say("Allow FITA to see your pictures, then choose Screenshots again.")
            return
        }
        worker.execute {
            val shots = runCatching { find(activity, game) }.getOrDefault(emptyList())
            activity.runOnUiThread {
                if(activity.isFinishing) return@runOnUiThread
                if(shots.isEmpty()) say("No screenshots of this game yet. Ones taken while it plays from FITA gather here.")
                else show(activity, title, shots)
            }
        }
    }

    private fun show(activity:Activity, title:String, shots:List<Uri>) {
        var at = 0
        val picture = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val caption = TextView(activity).apply {
            textSize = 14f; setTextColor(Color.rgb(255, 246, 223)); setShadowLayer(6f, 0f, 1f, Color.BLACK)
            setPadding(32, 16, 32, 20)
        }
        lateinit var turn:(Int)->Unit
        val dialog = object:Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {
            override fun dispatchKeyEvent(event:KeyEvent):Boolean {
                if(event.action != KeyEvent.ACTION_DOWN) return true
                when(event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_L1 -> turn(at - 1)
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_R1 -> turn(at + 1)
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_A -> dismiss()
                }
                return true
            }
        }
        turn = { index ->
            at = Math.floorMod(index, shots.size)
            caption.text = "$title    ${at + 1} / ${shots.size}    ◀ ▶    B  close"
            val uri = shots[at]
            picture.setImageDrawable(null)
            worker.execute {
                val bitmap = runCatching {
                    activity.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                picture.post { if(shots.getOrNull(at) == uri) picture.setImageBitmap(bitmap) }
            }
        }
        dialog.setContentView(FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(picture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(caption, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            setOnClickListener { turn(at + 1) }
        })
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        dialog.show()
        turn(0)
    }
}
