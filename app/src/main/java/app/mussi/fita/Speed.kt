package app.mussi.fita

import android.app.ActivityManager
import android.content.Context
import app.mussi.fita.core.Effort

/** How much FITA draws: what the player chose, or what this device turned out to manage. */
object Speed {
    private fun prefs(c: Context) = c.getSharedPreferences("speed", Context.MODE_PRIVATE)
    /** The last look at how many frames a second there are while things move. */
    @Volatile var rate = 0

    /** Little memory goes with a small processor: 3 GB and less. */
    fun small(c: Context): Boolean = c.getSystemService(ActivityManager::class.java).let { a -> a.isLowRamDevice || ActivityManager.MemoryInfo().also(a::getMemoryInfo).totalMem < 3_300_000_000L }

    private fun of(name: String?) = Effort.entries.firstOrNull { it.name == name }
    /** The player's choice, or null: FITA finds out. */
    fun wanted(c: Context): Effort? = of(prefs(c).getString("wanted", null))
    fun want(c: Context, e: Effort?) { prefs(c).edit().putString("wanted", e?.name).apply() }

    // A new FITA may be faster: it finds out again.
    private fun mark(c: Context) = "found " + c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun now(c: Context): Effort = wanted(c) ?: of(prefs(c).getString(mark(c), null)) ?: if (small(c)) Effort.LIGHT else Effort.FULL
    /** It didn't keep up. True: from now on there is less to draw. */
    fun less(c: Context): Boolean {
        if (wanted(c) != null) return false
        val next = Effort.entries.getOrNull(now(c).ordinal + 1) ?: return false
        prefs(c).edit().putString(mark(c), next.name).apply(); return true
    }
}
