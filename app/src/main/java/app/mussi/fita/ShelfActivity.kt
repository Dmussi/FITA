@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
package app.mussi.fita

import android.app.*
import org.json.JSONArray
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
        if(this is CompanionActivity) window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        shelf=ShelfView(this,this is CompanionActivity)
        setContentView(shelf)
        window.decorView.systemUiVisibility=5894
        shelf.details={ shelf.items.getOrNull(shelf.index)?.let { inspect(it) } }
        shelf.manual={
            val pdf=shelf.items.getOrNull(shelf.index)?.manual
            if(pdf==null) Toast.makeText(this,"Add a matching PDF in downloaded_media / system / manuals",Toast.LENGTH_LONG).show()
            else readManual(pdf)
        }
    }
    override fun onKeyDown(code:Int,e:KeyEvent):Boolean {
        if(shelf.launching && code!=KeyEvent.KEYCODE_BUTTON_B && code!=KeyEvent.KEYCODE_BACK) return true
        when(code) {
            KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN ->
                if(e.repeatCount==0 || shelf.multi()) shelf.vertical(if(code==KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
            KeyEvent.KEYCODE_BUTTON_L2,KeyEvent.KEYCODE_BUTTON_R2 -> if(e.repeatCount==0) triggerFlip(e.eventTime)
            KeyEvent.KEYCODE_BUTTON_SELECT -> if(e.repeatCount==0) shelf.changeTab(1)
            KeyEvent.KEYCODE_BUTTON_THUMBR -> if(e.repeatCount==0) shelf.details()
            KeyEvent.KEYCODE_BUTTON_THUMBL -> if(e.repeatCount==0) shelf.alphabet()
            KeyEvent.KEYCODE_DPAD_LEFT -> shelf.move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> shelf.move(1)
            KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_BUTTON_A ->
                if(e.repeatCount==0) { shelf.performClick() }
            KeyEvent.KEYCODE_BUTTON_B -> onBackPressed()
            // Start: the menu on release; held, Quick Settings (QuickPanel).
            KeyEvent.KEYCODE_BUTTON_START -> { if(e.repeatCount==0) { startHeld=false; e.startTracking() } }
            KeyEvent.KEYCODE_BUTTON_X -> if(e.repeatCount==0) { if(shelf.opened) shelf.manual() else shelf.browse() }
            KeyEvent.KEYCODE_BUTTON_Y -> if(e.repeatCount==0) shelf.favorite()
            KeyEvent.KEYCODE_BUTTON_L1,KeyEvent.KEYCODE_BUTTON_R1 ->
                shelf.systemStep(if(code==KeyEvent.KEYCODE_BUTTON_R1) 1 else -1)
            else -> return super.onKeyDown(code,e)
        }
        return true
    }
    override fun onKeyLongPress(code:Int,e:KeyEvent):Boolean {
        if(code==KeyEvent.KEYCODE_BUTTON_START) { startHeld=true; quickSettings(); return true }
        return super.onKeyLongPress(code,e)
    }
    override fun onKeyUp(code:Int,e:KeyEvent):Boolean {
        if(code==KeyEvent.KEYCODE_BUTTON_START) {
            if(!startHeld && !e.isCanceled && !shelf.launching) shelf.settings()
            startHeld=false
            return true
        }
        return super.onKeyUp(code,e)
    }
    private var startHeld=false
    /** Quick Settings, ported from D-Slot (QuickPanel). */
    open fun quickSettings() {}
    private var lastTrigger=-1000L
    private var triggerHeld=false
    private fun triggerFlip(time:Long) {
        // Some Android controllers send both an axis event and a button press.
        if(time-lastTrigger<220L) return
        lastTrigger=time
        shelf.flipBox()
    }
    override fun onGenericMotionEvent(event:MotionEvent):Boolean {
        if(!shelf.secondary && event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.actionMasked==MotionEvent.ACTION_MOVE) {
            val pressure=maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER),event.getAxisValue(MotionEvent.AXIS_RTRIGGER))
            if(pressure<.25f) triggerHeld=false
            if(pressure>.65f && !triggerHeld) {
                triggerHeld=true
                triggerFlip(event.eventTime)
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }
    override fun onBackPressed() {
        if(shelf.opened) shelf.reveal(false)
        else if(shelf.backFacing) shelf.flipBox()
        else if(shelf.tab!=0) shelf.showTab(0)
        else super.onBackPressed()
    }
}

class CompanionActivity:Panel() {
    // Some handhelds explicitly address controller events to the last touched display.
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(KeyEvent.isGamepadButton(event.keyCode) || event.isFromSource(InputDevice.SOURCE_DPAD) ||
            event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER ||
            event.keyCode==KeyEvent.KEYCODE_ENTER) {
            mainKeys?.invoke(event)
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun onKeyDown(code:Int,e:KeyEvent)=false
    private lateinit var clip:ClipView
    private var active=false
    private fun refreshClip() {
        clip.select(if(companionClip(active,shelf.tab,shelf.page)) current?.clip else null)
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val prefs=getSharedPreferences("shelf",MODE_PRIVATE)
        shelf.page=prefs.getInt("companionPage",2).coerceIn(0,4)
        shelf.enlarge={
            current?.let { g ->
                if(shelf.page==1 && g.clip!=null) {
                    clip.select(null)
                    movie(g.clip) { refreshClip() }
                }
                else inspect(g,listOf(0,3,4,1,2)[shelf.page])
            }
        }
        clip=ClipView(this)
        addContentView(clip,android.widget.FrameLayout.LayoutParams(2,2))
        shelf.pageChanged={ prefs.edit().putInt("companionPage",it).apply(); refreshClip() }
        shelf.tabChanged=::refreshClip
    }
    companion object {
        var mainKeys:((KeyEvent)->Boolean)?=null
        var visibleDisplay:Int?=null
            private set
        var listener:((Entry?)->Unit)?=null
        var current:Entry?=null
            set(value) { field=value; listener?.invoke(value) }
        /** While the setup wizard is open: the library so far, shown with
         *  FITA's name on this screen (SetupWizard). */
        var setup:String?=null
    }
    private val update:(Entry?)->Unit = {
        shelf.items=listOfNotNull(it)
        shelf.showFanart=getSharedPreferences("shelf",MODE_PRIVATE).getBoolean("fanart",false)
        shelf.syncStats()
        refreshClip()
        shelf.invalidate()
    }
    override fun onStart() {
        super.onStart()
        val id=windowManager.defaultDisplay.displayId
        if(id==intent.getIntExtra("primary",-1)) { finish(); return }
        visibleDisplay=id
        active=true
        listener=update
        update(current)
    }
    override fun onStop() {
        active=false
        refreshClip()
        if(listener===update) { listener=null; visibleDisplay=null }
        super.onStop()
    }
}

class ShelfActivity:Panel() {
    private val mainInput:(KeyEvent)->Boolean={ event -> dispatchKeyEvent(event) }
    override fun onStart() {
        super.onStart()
        CompanionActivity.mainKeys=mainInput
    }
    private var session:String?=null
    private var away=0L
    private val updater by lazy { Updates(this) }
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private var attempted:Int?=null
    private var foreground=false
    private val checkDisplay=Runnable {
        if(foreground && !isFinishing && prefs.getBoolean("dual",true)) companionScreen()
    }
    private val displayListener=object:DisplayManager.DisplayListener {
        override fun onDisplayAdded(id:Int) = schedule()
        override fun onDisplayChanged(id:Int) = schedule()
        override fun onDisplayRemoved(id:Int) {
            if(id==attempted) attempted=null
            schedule()
        }
        private fun schedule() {
            shelf.removeCallbacks(checkDisplay)
            shelf.postDelayed(checkDisplay,180)
        }
    }
    override fun onResume() {
        super.onResume()
        foreground=true
        val elapsed=android.os.SystemClock.uptimeMillis()-away
        session?.let { id ->
            if(away>0 && elapsed in 3000L..86400000L) {
                val key="played:"+id
                prefs.edit().putLong(key,prefs.getLong(key,0)+elapsed).apply()
                // When it played, for the week graph and Screenshots (PlayLog).
                val now=System.currentTimeMillis()
                runCatching { PlayLog.add(filesDir,PlayLog.Session(id,now-elapsed,now)) }
                CompanionActivity.listener?.invoke(CompanionActivity.current)
            }
        }
        session=null; away=0L
        displays.registerDisplayListener(displayListener,null)
        shelf.post(checkDisplay)
        updater.resume()
    }
    override fun onPause() {
        if(session!=null) away=android.os.SystemClock.uptimeMillis()
        foreground=false
        displays.unregisterDisplayListener(displayListener)
        shelf.removeCallbacks(checkDisplay)
        shelf.cancelLaunch()
        updater.pause()
        super.onPause()
    }
    override fun onStop() {
        if(CompanionActivity.mainKeys===mainInput) CompanionActivity.mainKeys=null
        attempted=null
        super.onStop()
    }
    private val prefs by lazy { getSharedPreferences("shelf",MODE_PRIVATE) }
    private val favorites by lazy { prefs.getStringSet("favorites",emptySet()).orEmpty().toMutableSet() }
    private var recent=listOf<String>()
    private var catalog=GameIndex(emptyList())
    private var picker:LibraryDialog?=null
    private fun toggleFavorite(i:Int) {
        val game=shelf.items.getOrNull(i) ?: return
        val added=favorites.add(game.id)
        if(!added) favorites.remove(game.id)
        prefs.edit().putStringSet("favorites",favorites.toSet()).apply()
        shelf.starred=shelf.items.getOrNull(shelf.index)?.id in favorites
        shelf.invalidate()
        CompanionActivity.listener?.invoke(shelf.items.getOrNull(shelf.index))
        toast(if(added) "Added to favorites" else "Removed from favorites")
    }
    private fun browseLibrary() {
        if(shelf.items.isEmpty()) { settings(); return }
        if(picker!=null) return
        picker=LibraryDialog(this,shelf.items,catalog,shelf.index,favorites,recent,::toggleFavorite) { i ->
            shelf.showTab(2)
            shelf.select(i)
        }.apply { setOnDismissListener { picker=null }; show() }
    }
    private val worker=Executors.newSingleThreadExecutor()
    private var generation=0
    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        shelf.settings=::settings
        shelf.mode=LayoutMode.values()[prefs.getInt("layout",0).coerceIn(0,3)]
        shelf.sizeChoice=prefs.getInt("size",1).coerceIn(0,2)
        shelf.alphabet={
            val letters=shelf.systemRange.filter { it in shelf.items.indices }.distinctBy { letter(shelf.items[it].title) }
            if(letters.isNotEmpty()) AlertDialog.Builder(this).setTitle("Jump to letter")
                .setItems(letters.map { letter(shelf.items[it].title).toString() }.toTypedArray()) { _,i ->
                    shelf.showTab(2); shelf.select(letters[i])
                }.show()
        }
        val history=runCatching { JSONArray(prefs.getString("recent","[]")) }.getOrNull() ?: JSONArray()
        recent=List(history.length()) { history.optString(it) }
        shelf.browse=::browseLibrary
        shelf.favorite={ toggleFavorite(shelf.index) }
        shelf.showFanart=prefs.getBoolean("fanart",false)
        shelf.motion=prefs.getBoolean("motion",true)
        shelf.systemStep={ dir ->
            if(shelf.tab==0) shelf.showTab(1)
            val next=catalog.systemStep(shelf.index,dir)
            if(next!=shelf.index) {
                if(shelf.tab==1) shelf.select(next) else shelf.move(next-shelf.index)
            }
        }
        shelf.activate={ shelf.items.getOrNull(shelf.index)?.let { launch(it) } ?: settings() }
        shelf.jump={ i ->
            shelf.index=i
            val game=shelf.items[i]
            shelf.starred=game.id in favorites
            shelf.systemRange=catalog.range(i)
            shelf.syncStats()
            CompanionActivity.current=game
            prefs.edit().putString("last",game.uri.toString()).apply()
            shelf.invalidate()
        }
        reload()
        // First run: the setup wizard. Shelves set up before it existed skip it.
        if(prefs.getString("roms",null)!=null && !prefs.contains("setupDone")) prefs.edit().putBoolean("setupDone",true).apply()
        if(!prefs.getBoolean("setupDone",false)) setupWizard()
    }
    private var wizard:SetupWizard?=null
    internal fun setupWizard() {
        if(wizard?.isShowing==true) return
        wizard=SetupWizard(this).apply { setOnDismissListener { wizard=null; CompanionActivity.setup=null
            CompanionActivity.listener?.invoke(CompanionActivity.current) }; show() }
    }
    /** The wizard's Download: FITA's artwork download, for the whole library. */
    internal fun downloadArtwork() = scrapeMenu(shelf.items,null) { reload() }
    /** The emulators installed that FITA can start games with. */
    internal fun emulatorsFound():List<String> {
        fun has(pkg:String)=runCatching { packageManager.getApplicationInfo(pkg,0).enabled }.getOrDefault(false)
        val names=linkedMapOf(
            "com.retroarch.aarch64" to "RetroArch","com.retroarch" to "RetroArch",
            "org.dolphinemu.dolphinemu" to "Dolphin","dev.eden.eden_emulator" to "Eden","org.yuzu.yuzu_emu" to "Yuzu",
            "org.sudachi.sudachi_emu" to "Sudachi","org.citron.citron_emu" to "Citron",
            "dev.nxnative.android.peanuts" to "Peanuts Native","dev.bananative.android" to "Peanuts Native")
        return names.filterKeys(::has).values.distinct()
    }
    override fun onDestroy() { picker?.dismiss(); updater.close(); worker.shutdownNow(); super.onDestroy() }
    private fun reload() {
        val root=prefs.getString("roms",null) ?: return
        val media=prefs.getString("media",null)
        val token=++generation
        shelf.reset()
        Pictures.refresh()
        catalog=GameIndex(emptyList())
        shelf.items=emptyList(); shelf.message="Reading library…"; shelf.invalidate()
        wizard?.refresh()
        worker.execute {
            var missingArtwork=false
            val result=runCatching { scan(Uri.parse(root),media?.let(Uri::parse)) }
                .recoverCatching { error ->
                    if(media==null) throw error
                    scan(Uri.parse(root),null).also { missingArtwork=true }
                }
            val prepared=GameIndex(result.getOrDefault(emptyList()).map { IndexedGame(it.id,it.system,if(it.system=="switch") it.title+"."+it.file.substringAfterLast('.') else it.file) })
            runOnUiThread {
                if(isDestroyed || token!=generation) return@runOnUiThread
                catalog=prepared
                shelf.starts=prepared.starts
                shelf.items=result.getOrDefault(emptyList())
                shelf.homeGames=homeOrder(shelf.items.map { it.id },recent)
                if(shelf.homeGames.isEmpty()) shelf.showTab(0)
                if(missingArtwork) toast("Artwork unavailable. Reconnect downloaded_media in Settings.")
                wizard?.refresh()
                if(shelf.items.isEmpty()) {
                    CompanionActivity.current=null
                    shelf.message=if(result.isFailure) "Check folder access in settings" else "No games found in system folders"
                    shelf.invalidate()
                } else {
                    val saved=shelf.items.indexOfFirst { it.id==prefs.getString("last",null) }.coerceAtLeast(0)
                    shelf.jump(if(shelf.tab==0) shelf.homeGames.firstOrNull() ?: saved else saved)
                }
            }
        }
    }
    private fun settings() {
        val dual=prefs.getBoolean("dual",true)
        val g=shelf.items.getOrNull(shelf.index)
        val options=mutableListOf("Choose ROMs parent folder","Choose ES-DE downloaded_media","Rescan library",
            if(dual) "Automatic companion · On" else "Automatic companion · Off","Disconnect artwork folder")
        if(g!=null) { options.add("Emulator for "+g.system.uppercase()); options.add("Emulator for this game") }
        val backgroundIndex=options.size
        options.add(if(shelf.showFanart) "Always show the ’90s bedroom" else "Use game fan art when available")
        val motion=options.size
        options.add("Room motion · "+if(shelf.motion) "On" else "Off")
        val navigation=options.size
        options.add("Navigation sounds · "+if(prefs.getBoolean("navigation",false)) "On" else "Off")
        val sounds=options.size
        options.add("Case sounds · "+if(prefs.getBoolean("caseSounds",false)) "On" else "Off")
        val haptics=options.size
        options.add("Touch feedback · "+if(prefs.getBoolean("haptics",true)) "On" else "Off")
        val layout=options.size
        options.add("Library view · "+shelf.mode.caption)
        val size=options.size
        val sizes=arrayOf("Small","Medium","Large")
        options.add("Box size · "+sizes[shelf.sizeChoice])
        val info=options.size
        options.add("Game details and media")
        val shotsIndex=options.size
        options.add("Screenshots")
        val updateIndex=options.size
        options.add("Check for updates")
        val scrapeIndex=options.size
        options.add("Download missing artwork")
        val wizardIndex=options.size
        options.add("Setup wizard")
        fun select(i:Int) {
            when(i) {
                scrapeIndex -> scrapeMenu(shelf.items,g) { reload() }
                wizardIndex -> setupWizard()
                layout -> AlertDialog.Builder(this).setTitle("Library view")
                    .setItems(LayoutMode.values().map { it.caption }.toTypedArray()) { _,n ->
                        shelf.mode=LayoutMode.values()[n]; prefs.edit().putInt("layout",n).apply(); shelf.showTab(2)
                    }.show()
                size -> AlertDialog.Builder(this).setTitle("Box size").setItems(sizes) { _,n ->
                    shelf.sizeChoice=n; prefs.edit().putInt("size",n).apply(); shelf.showTab(2)
                }.show()
                info -> if(g!=null) shelf.details() else toast("Select a game first")
                shotsIndex -> if(g!=null) Screenshots.open(this,g.title,g.id,::toast) else toast("Select a game first")
                motion,navigation,sounds,haptics -> {
                    val key=when(i) { motion->"motion"; navigation->"navigation"; sounds->"caseSounds"; else->"haptics" }
                    val enabled=!prefs.getBoolean(key,i!=navigation && i!=sounds)
                    prefs.edit().putBoolean(key,enabled).apply()
                    if(i==motion) { shelf.motion=enabled; shelf.invalidate() }
                    toast(if(enabled) "Enabled" else "Disabled")
                }
                backgroundIndex -> {
                    shelf.showFanart=!shelf.showFanart
                    prefs.edit().putBoolean("fanart",shelf.showFanart).apply()
                    shelf.invalidate()
                    CompanionActivity.listener?.invoke(g)
                }
                updateIndex -> updater.check(true)
                0,1 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),100+i)
                2 -> reload()
                3 -> toggleCompanion()
                4 -> { prefs.edit().remove("media").apply(); reload() }
                else -> choose(g!!,if(i==5) g.system else g.uri.toString(),false)
            }
        }
        val categories=linkedMapOf(
            "Library & folders" to listOf(wizardIndex,2,scrapeIndex,0,1,4),
            "Appearance" to listOf(layout,size,backgroundIndex,motion),
            "Sound & touch" to listOf(navigation,sounds,haptics),
            "Second screen" to listOf(3)
        )
        if(g!=null) categories["Game & emulators"]=listOf(info,shotsIndex,5,6)
        val titles=listOf("Quick settings","Random game")+categories.keys.toList()+listOf("Get Apps","Community",options[updateIndex])
        AlertDialog.Builder(this).setTitle("FITA  /  v"+updater.version).setItems(titles.toTypedArray()) { _,row ->
            val title=titles[row]
            if(title=="Get Apps") { AppStore.openWindow(this) {}; return@setItems }
            if(title=="Quick settings") { quickSettings(); return@setItems }
            // Ported from D-Slot: a game at random from the whole library.
            if(title=="Random game") {
                if(shelf.items.isEmpty()) toast("Choose your ROMs folder first")
                else { shelf.showTab(2); shelf.select(kotlin.random.Random.nextInt(shelf.items.size)) }
                return@setItems
            }
            if(title=="Community") { community(); return@setItems }
            val indices=categories[title]
            if(indices==null) select(updateIndex)
            else AlertDialog.Builder(this)
                .setTitle(if(indices.contains(3)) "Touch-only companion" else title)
                .setItems(indices.map { options[it] }.toTypedArray()) { _,item -> select(indices[item]) }
                .setNegativeButton("Back") { _,_ -> settings() }
                .setOnCancelListener { settings() }
                .show()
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
            wizard?.refresh()
        } catch(_:SecurityException) { toast("Choose a folder that allows persistent read access") }
    }
    /** Start > Second screen, and Quick Settings' Companion tile. */
    internal fun toggleCompanion() {
        if(prefs.getBoolean("dual",true)) {
            attempted=null
            prefs.edit().putBoolean("dual",false).apply()
            getSystemService(ActivityManager::class.java).appTasks.filter {
                it.taskInfo.baseIntent.component?.className==CompanionActivity::class.java.name
            }.forEach { it.finishAndRemoveTask() }
        } else {
            prefs.edit().putBoolean("dual",true).apply()
            companionScreen(true)
        }
    }
    internal fun companionOn()=prefs.getBoolean("dual",true)
    internal fun hasSecondScreen():Boolean {
        val primary=windowManager.defaultDisplay.displayId
        return displays.displays.any {
            it.displayId!=primary && it.isValid && it.state==Display.STATE_ON && it.flags and Display.FLAG_PRIVATE==0
        }
    }
    override fun quickSettings() { if(!shelf.launching) QuickPanel.open(this) {} }
    private fun companionScreen(manual:Boolean=false) {
        val primary=windowManager.defaultDisplay.displayId
        val other=displays.displays.firstOrNull {
            it.displayId!=primary && it.isValid && it.state==Display.STATE_ON && it.flags and Display.FLAG_PRIVATE==0
        }
        if(other==null || !packageManager.hasSystemFeature("android.software.activities_on_secondary_displays")) {
            attempted=null
            if(manual) toast("Companion enabled. Waiting for a second display.")
            return
        }
        if(CompanionActivity.visibleDisplay==other.displayId) { attempted=null; return }
        if(!manual && attempted==other.displayId) return
        attempted=other.displayId
        try {
            startActivity(Intent(this,CompanionActivity::class.java).putExtra("primary",primary)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                ActivityOptions.makeBasic().setLaunchDisplayId(other.displayId).toBundle())
        } catch(_:RuntimeException) { if(manual) toast("Android refused the second display") }
    }
    private fun choose(g:Entry,id:String,play:Boolean) {
        val choices=mutableListOf<Pair<String,String?>>()
        for((pkg,component) in standalone(g.system)) {
            val info=runCatching { packageManager.getActivityInfo(component,0) }.getOrNull() ?: continue
            if(info.enabled && info.exported)
                choices.add(info.applicationInfo.loadLabel(packageManager).toString()+" (direct)" to "direct:$pkg")
        }
        val retro=listOf("com.retroarch","com.retroarch.aarch64")
        if(cores(g.system).isNotEmpty() && g.path!=null) for(pkg in retro) {
            if(runCatching { packageManager.getApplicationInfo(pkg,0).enabled }.getOrDefault(false))
                choices.add(("RetroArch · "+if(pkg.endsWith("64")) "64-bit" else "Standard") to pkg)
        }
        val handlers=packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW,g.uri),android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        handlers.distinctBy { it.activityInfo.packageName }.forEach {
            val pkg=it.activityInfo.packageName
            if(pkg !in retro && pkg!=packageName && it.activityInfo.exported)
                choices.add(it.loadLabel(packageManager).toString()+" · Android handler" to pkg)
        }
        choices.add("Android app picker" to "Android app picker")
        if(!play) choices.add((if(id==g.id) "Use system default" else "Reset choice") to null)
        fun save(pkg:String?,core:String?=null) {
            prefs.edit().putString(id,pkg).putString("core:"+id,core).apply()
            if(play) launch(g)
        }
        AlertDialog.Builder(this).setTitle("Launch with").setItems(choices.map { it.first }.toTypedArray()) { _,i ->
            val pkg=choices[i].second
            if(pkg!=null && pkg in retro) {
                val available=cores(g.system)
                AlertDialog.Builder(this).setTitle("Choose a core installed in RetroArch")
                    .setItems(available.toTypedArray()) { _,n -> save(pkg,available[n]) }.show()
            } else save(pkg)
        }.show()
    }
    private fun standalone(system:String):Map<String,ComponentName> = when(system) {
        "gc" -> mapOf("org.dolphinemu.dolphinemu" to ComponentName("org.dolphinemu.dolphinemu",
            "org.dolphinemu.dolphinemu.ui.main.TvMainActivity"))
        "switch" -> listOf("dev.eden.eden_emulator","org.yuzu.yuzu_emu","org.sudachi.sudachi_emu","org.citron.citron_emu").associateWith { pkg ->
            val base=if(pkg=="dev.eden.eden_emulator") "org.yuzu.yuzu_emu" else pkg
            ComponentName(pkg,"$base.activities.EmulationActivity")
        }
        else -> emptyMap()
    }
    private fun launch(g:Entry) {
        val native=isNativeSwitch(g.system,g.file)
        val pkg=if(native) listOf("dev.nxnative.android.peanuts","dev.bananative.android").firstOrNull {
            runCatching { packageManager.getActivityInfo(ComponentName(it,"$it.Launch"),0).exported }.getOrDefault(false)
        } ?: return toast("Install Peanuts Native to open .nup games")
        else prefs.getString(g.uri.toString(),prefs.getString(g.system,null)) ?: return choose(g,g.system,true)
        val intent=if(native) {
            Intent(Intent.ACTION_VIEW,g.uri).setClassName(pkg,"$pkg.Launch")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
                    clipData=ClipData.newRawUri("Game",g.uri)
                    g.path?.let { putExtra("game",it) }
                }
        } else if(pkg.startsWith("direct:")) {
            val target=standalone(g.system)[pkg.removePrefix("direct:")] ?: return choose(g,g.system,true)
            val direct=if(g.system=="gc") Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                .putExtra("AutoStartFile",g.uri.toString())
            else Intent("android.nfc.action.TECH_DISCOVERED",g.uri)
            direct.setComponent(target).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
                clipData=ClipData.newRawUri("Game",g.uri)
            }
        } else if(pkg.startsWith("com.retroarch")) {
            val path=g.path ?: return toast("RetroArch requires a local storage path")
            val owner=if(prefs.contains(g.id)) g.id else g.system
            val core=prefs.getString("core:"+owner,null)?.takeIf { it in cores(g.system) }
                ?: cores(g.system).firstOrNull() ?: return toast("Choose a standalone emulator")
            Intent(Intent.ACTION_MAIN).setClassName(pkg,"com.retroarch.browser.retroactivity.RetroActivityFuture")
                .putExtra("ROM",path).putExtra("LIBRETRO","/data/data/$pkg/cores/${core}_libretro_android.so")
                .putExtra("CONFIGFILE","/storage/emulated/0/Android/data/$pkg/files/retroarch.cfg")
        } else Intent(Intent.ACTION_VIEW,g.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
            if(pkg!="Android app picker") setPackage(pkg)
        }
        try {
            startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(windowManager.defaultDisplay.displayId).toBundle())
            session=g.id
            recent=rememberLaunch(recent,g.id)
            val key="launches:"+g.id
            prefs.edit().putString("recent",JSONArray(recent).toString())
                .putInt(key,prefs.getInt(key,0)+1).putLong("date:"+g.id,System.currentTimeMillis()).apply()
            shelf.homeGames=homeOrder(shelf.items.map { it.id },recent)
            shelf.syncStats()
            CompanionActivity.listener?.invoke(g)
        } catch(_:RuntimeException) { toast("No compatible emulator opened. Change emulator in settings.") }
    }
}
