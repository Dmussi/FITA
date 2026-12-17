package app.mussi.fita

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface

/** Quick Settings' colours: FITA's navy panels and mint accent. */
internal object QuickColours {
    val ground: Int = 0xff191c2e.toInt()
    val surface: Int = 0xff2d314c.toInt()
    val ink: Int = 0xfff6f7ff.toInt()
    val muted: Int = 0xffb1b7cd.toInt()
    val accent: Int = 0xff6cfad0.toInt()
    val selected: Int = 0xff22443f.toInt()
    /** Light ground? Never in FITA; kept so the shared drawing reads the same. */
    const val light = false
    fun font(context: Context): Typeface = Typeface.DEFAULT
    fun dp(context: Context, v: Int): Int = (v * context.resources.displayMetrics.density + 0.5f).toInt()
}
