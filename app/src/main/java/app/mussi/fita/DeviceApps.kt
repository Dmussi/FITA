package app.mussi.fita

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.Settings
import java.util.concurrent.ConcurrentHashMap

/** Every app on this device that can be opened, for the Apps page: with it FITA can be the home screen. */
object DeviceApps {
    class App(val at: ComponentName, val name: String) { val id: String get() = at.flattenToShortString() }

    private fun prefs(c: Context) = c.getSharedPreferences("apps-here", Context.MODE_PRIVATE)
    private fun pins(c: Context): Set<String> = prefs(c).getStringSet("pins", emptySet()).orEmpty()
    fun pinned(c: Context, app: App) = app.id in pins(c)
    fun pin(c: Context, app: App, on: Boolean) = prefs(c).edit().putStringSet("pins", if (on) pins(c) + app.id else pins(c) - app.id).apply()

    /** As it was last looked at: there at once, and looked at again behind it. */
    @Volatile var kept: List<App>? = null; private set
    private val icons = ConcurrentHashMap<String, Bitmap>()

    /** The pinned ones first, then by name. Slow: off the main thread. */
    fun all(c: Context): List<App> = sorted(c, c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != c.packageName && it.activityInfo.exported }
        .map { App(ComponentName(it.activityInfo.packageName, it.activityInfo.name), it.loadLabel(c.packageManager).toString().trim().ifEmpty { it.activityInfo.packageName }) }.distinctBy { it.id }).also { kept = it }
    fun sorted(c: Context, all: List<App>): List<App> = pins(c).let { p -> all.sortedWith(compareBy<App> { it.id !in p }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }) }

    fun icon(app: App): Bitmap? = icons[app.id]
    fun icon(c: Context, app: App, edge: Int): Bitmap = icons[app.id] ?: c.packageManager.getActivityIcon(app.at).let { d ->
        Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, edge, edge); d.draw(Canvas(it)) }
    }.also { icons[app.id] = it }

    /** False: it is gone, or won't open. */
    fun open(a: Activity, app: App): Boolean {
        // It may be an emulator: nothing is synced under its games.
        DriveSync.halt = true
        return runCatching { a.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)) }.isSuccess.also { if (!it) DriveSync.halt = false }
    }
    /** Android's own page about it, where it can be uninstalled too. */
    fun about(a: Activity, app: App) { runCatching { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.at.packageName, null))) } }

    /** The Home button brings FITA up. Since Android 10 that is a role an app holds; who answers a home intent can be another one. */
    fun home(c: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 29) runCatching { c.getSystemService(android.app.role.RoleManager::class.java).run { if (isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) return isRoleHeld(android.app.role.RoleManager.ROLE_HOME) } }
        return c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == c.packageName
    }
    /** Android's page where the player chooses. False: this Android has none. */
    fun chooseHome(a: Activity): Boolean = listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).any { runCatching { a.startActivity(Intent(it)) }.isSuccess }
}
