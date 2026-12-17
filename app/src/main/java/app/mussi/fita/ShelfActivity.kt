@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
package app.mussi.fita

import android.app.*
import android.os.Bundle
import android.content.*
import android.view.*
import android.net.Uri
import android.widget.Toast
import android.hardware.display.DisplayManager
import java.util.concurrent.Executors

open class Panel:Activity() {
    lateinit var shelf:ShelfView
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        shelf=ShelfView(this,this is CompanionActivity)
        setContentView(shelf)
        window.decorView.systemUiVisibility=5894
    }
    override fun onKeyDown(code:Int,e:KeyEvent):Boolean {
        when(code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> shelf.move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> shelf.move(1)
            KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_BUTTON_A ->
                if(e.repeatCount==0) { if(shelf.secondary) shelf.move(1) else shelf.performClick() }
            KeyEvent.KEYCODE_BUTTON_B -> onBackPressed()
            KeyEvent.KEYCODE_BUTTON_START -> shelf.settings()
            KeyEvent.KEYCODE_BUTTON_L1,KeyEvent.KEYCODE_BUTTON_R1 -> {
                val list=shelf.items
                if(list.isNotEmpty()) {
                    val starts=list.indices.filter { it==0 || list[it].system!=list[it-1].system }
                    val next=if(code==KeyEvent.KEYCODE_BUTTON_R1) starts.firstOrNull { it>shelf.index } ?: 0
                        else starts.lastOrNull { it<shelf.index && list[it].system!=list[shelf.index].system } ?: starts.last()
                    shelf.move(next-shelf.index)
                }
            }
            else -> return super.onKeyDown(code,e)
        }
        return true
    }
    override fun onBackPressed() { if(shelf.opened) shelf.reveal(false) else super.onBackPressed() }
}

class CompanionActivity:Panel() {
    companion object {
        var listener:((Entry?)->Unit)?=null
        var current:Entry?=null
            set(value) { field=value; listener?.invoke(value) }
    }
    private val update:(Entry?)->Unit = {
        shelf.items=listOfNotNull(it); shelf.invalidate()
    }
    override fun onStart() { super.onStart(); listener=update; update(current) }
    override fun onStop() { if(listener===update) listener=null; super.onStop() }
}

class ShelfActivity:Panel() {
    private val updater by lazy { Updates(this) }
    override fun onResume() {
        super.onResume()
        updater.resume()
    }
    override fun onPause() {
        updater.pause()
        super.onPause()
    }
    private val prefs by lazy { getSharedPreferences("shelf",MODE_PRIVATE) }
    private val worker=Executors.newSingleThreadExecutor()
    private var generation=0
    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        shelf.settings=::settings
        shelf.activate={ shelf.items.getOrNull(shelf.index)?.let { launch(it) } ?: settings() }
        shelf.jump={ i ->
            shelf.index=i
            val game=shelf.items[i]
            CompanionActivity.current=game
            prefs.edit().putString("last",game.uri.toString()).apply()
            shelf.invalidate()
        }
        reload()
        if(prefs.getBoolean("dual",false)) shelf.post { companionScreen() }
    }
    override fun onDestroy() { updater.close(); worker.shutdownNow(); super.onDestroy() }
    private fun reload() {
        val root=prefs.getString("roms",null) ?: return
        val media=prefs.getString("media",null)
        val token=++generation
        shelf.reveal(false)
        shelf.items=emptyList(); shelf.message="Reading library…"; shelf.invalidate()
        worker.execute {
            val result=runCatching { scan(Uri.parse(root),media?.let(Uri::parse)) }
            runOnUiThread {
                if(isDestroyed || token!=generation) return@runOnUiThread
                shelf.items=result.getOrDefault(emptyList())
                if(shelf.items.isEmpty()) {
                    CompanionActivity.current=null
                    shelf.message=if(result.isFailure) "Check folder access in settings" else "No games found in system folders"
                    shelf.invalidate()
                } else shelf.jump(shelf.items.indexOfFirst { it.uri.toString()==prefs.getString("last",null) }.coerceAtLeast(0))
            }
        }
    }
    private fun settings() {
        val dual=prefs.getBoolean("dual",false)
        val g=shelf.items.getOrNull(shelf.index)
        val options=mutableListOf("Choose ROMs parent folder","Choose ES-DE downloaded_media","Rescan library",
            if(dual) "Turn off companion" else "Start second-screen companion","Disconnect artwork folder")
        if(g!=null) { options.add("Emulator for "+g.system.uppercase()); options.add("Emulator for this game") }
        val updateIndex=options.size
        options.add("Check for updates")
        AlertDialog.Builder(this).setTitle("FITA  /  v"+updater.version).setItems(options.toTypedArray()) { _,i ->
            when(i) {
                updateIndex -> updater.check(true)
                0,1 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),100+i)
                2 -> reload()
                3 -> if(dual) {
                    prefs.edit().putBoolean("dual",false).apply()
                    getSystemService(ActivityManager::class.java).appTasks.filter {
                        it.taskInfo.baseIntent.component?.className==CompanionActivity::class.java.name
                    }.forEach { it.finishAndRemoveTask() }
                } else companionScreen()
                4 -> { prefs.edit().remove("media").apply(); reload() }
                else -> choose(g!!,if(i==5) g.system else g.uri.toString(),false)
            }
        }.show()
    }
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data)
        val uri=data?.data ?: return
        if(result!=RESULT_OK || request !in 100..101) return
        try {
            contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            prefs.edit().putString(if(request==100) "roms" else "media",uri.toString()).apply()
            reload()
        } catch(_:SecurityException) { toast("Choose a folder that allows persistent read access") }
    }
    private fun companionScreen() {
        val other=getSystemService(DisplayManager::class.java).displays.firstOrNull {
            it.displayId!=windowManager.defaultDisplay.displayId && it.state!=Display.STATE_OFF && it.flags and Display.FLAG_PRIVATE==0
        }
        if(other==null || !packageManager.hasSystemFeature("android.software.activities_on_secondary_displays")) {
            toast("No available second display"); return
        }
        try {
            startActivity(Intent(this,CompanionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                ActivityOptions.makeBasic().setLaunchDisplayId(other.displayId).toBundle())
            prefs.edit().putBoolean("dual",true).apply()
        } catch(_:RuntimeException) { toast("Android refused the second display") }
    }
    private fun choose(g:Entry,id:String,play:Boolean) {
        val choices=mutableListOf("Android app picker")
        if(systems[g.system]!!.core.isNotEmpty() && g.path!=null) choices.addAll(listOf("com.retroarch","com.retroarch.aarch64"))
        if(!play) choices.add("Reset choice")
        AlertDialog.Builder(this).setTitle("Launch with").setItems(choices.toTypedArray()) { _,i ->
            prefs.edit().putString(id,choices[i].takeUnless { it=="Reset choice" }).apply()
            if(play) launch(g)
        }.show()
    }
    private fun launch(g:Entry) {
        val pkg=prefs.getString(g.uri.toString(),prefs.getString(g.system,null)) ?: return choose(g,g.system,true)
        val intent=if(pkg.startsWith("com.retroarch")) {
            val path=g.path ?: return toast("RetroArch requires a local storage path")
            val core=systems[g.system]!!.core
            Intent(Intent.ACTION_MAIN).setClassName(pkg,"com.retroarch.browser.retroactivity.RetroActivityFuture")
                .putExtra("ROM",path).putExtra("LIBRETRO","/data/data/$pkg/cores/${core}_libretro_android.so")
                .putExtra("CONFIGFILE","/storage/emulated/0/Android/data/$pkg/files/retroarch.cfg")
        } else Intent(Intent.ACTION_VIEW,g.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(windowManager.defaultDisplay.displayId).toBundle())
        } catch(_:RuntimeException) { toast("No compatible emulator opened. Change emulator in settings.") }
    }
}
