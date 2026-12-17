package app.mussi.fita

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

val artRepos=mapOf(
    "atari2600" to "Atari_-_2600","pcengine" to "NEC_-_PC_Engine_-_TurboGrafx_16",
    "gamegear" to "Sega_-_Game_Gear","mastersystem" to "Sega_-_Master_System_-_Mark_III",
    "genesis" to "Sega_-_Mega_Drive_-_Genesis","megadrive" to "Sega_-_Mega_Drive_-_Genesis",
    "gb" to "Nintendo_-_Game_Boy","gbc" to "Nintendo_-_Game_Boy_Color","gba" to "Nintendo_-_Game_Boy_Advance",
    "gc" to "Nintendo_-_GameCube","nds" to "Nintendo_-_Nintendo_DS","3ds" to "Nintendo_-_Nintendo_3DS",
    "nes" to "Nintendo_-_Nintendo_Entertainment_System","snes" to "Nintendo_-_Super_Nintendo_Entertainment_System",
    "n64" to "Nintendo_-_Nintendo_64","psx" to "Sony_-_PlayStation","psp" to "Sony_-_PlayStation_Portable"
)
fun artNames(file:String):List<String> {
    val exact=file.substringBeforeLast('.').map { if(it in "&*/:`<>?\\|\"") '_' else it }.joinToString("").trim()
    return if('(' in exact) listOf(exact) else listOf(exact,"$exact (USA)","$exact (World)")
}
internal fun Entry.artId()=MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }

fun Entry.withDownloads(root:File,files:Set<String>):Entry {
    if(cover!=null && shot!=null && label!=null) return this
    val prefix=artId()
    fun local(type:String)=("$prefix-$type.png").takeIf { it in files }?.let { Uri.fromFile(File(root,"art/$it")) }
    return copy(cover=cover ?: local("Boxarts"),shot=shot ?: local("Snaps"),label=label ?: local("Media"))
}

private fun fetchArt(urls:List<String>,target:File,stop:AtomicBoolean):Boolean {
    if(target.isFile) return false
    for(url in urls) {
        if(stop.get()) return false
        Thread.sleep(250)
        val connection=URL(url).openConnection() as HttpURLConnection
        val temp=File(target.path+".part")
        try {
            connection.connectTimeout=7000
            connection.readTimeout=10000
            connection.instanceFollowRedirects=false
            connection.setRequestProperty("User-Agent","FITA/0.8.4")
            if(connection.responseCode==404) continue
            check(connection.responseCode==200)
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer=ByteArray(16384)
                    var total=0
                    while(true) {
                        if(stop.get()) return false
                        val n=input.read(buffer)
                        if(n<0) break
                        total+=n
                        check(total<=8*1024*1024)
                        output.write(buffer,0,n)
                    }
                }
            }
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(temp.path,bounds)
            check(bounds.outMimeType in listOf("image/png","image/jpeg","image/webp") && bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192)
            check(temp.renameTo(target))
            return true
        } finally {
            connection.disconnect()
            temp.delete()
        }
    }
    return false
}

private val scraping=AtomicBoolean()
fun Activity.scrapeScope(games:List<Entry>,selected:Entry?,provider:Provider,refresh:()->Unit) {
    val supported=if(provider.name==LR) artRepos.keys else screenIds.keys
    val groups=mutableListOf<Pair<String,List<Entry>>>()
    if(selected!=null && selected.system in supported) {
        groups.add("This game" to listOf(selected))
        groups.add(systems.getValue(selected.system).name to games.filter { it.system==selected.system })
    }
    val switchCovers="Switch · Missing covers only"
    if(provider.name==DB && games.any { it.system=="switch" && it.missingCover })
        groups.add(switchCovers to games.filter { it.system=="switch" && it.missingCover })
    groups.add("All supported systems" to games.filter { it.system in supported })
    AlertDialog.Builder(this).setTitle("Download missing artwork")
        .setItems(groups.map { it.first }.toTypedArray()) { _,index ->
            val queue=groups[index].second.filter { it.missingCover || it.shot==null || (provider.name==SS && it.label==null) }
            if(queue.isEmpty()) {
                AlertDialog.Builder(this).setMessage("No missing artwork for supported games."+if(provider.name==LR) " Libretro excludes Switch." else "")
                    .setPositiveButton("OK",null).show()
                return@setItems
            }
            val coversOnly=groups[index].first==switchCovers
            val custom=if(queue.size==1 && provider.name!=LR) android.widget.EditText(this).apply {
                setSingleLine()
                setText(queue.first().lookupTitle)
                hint="Game title"
            } else null
            AlertDialog.Builder(this).setTitle(provider.name)
                .apply { if(custom!=null) setView(custom) }
                .setMessage("Check ${queue.size} games for missing artwork? Existing art is kept. Keep FITA open. "+
                    if(provider.name==LR) "Game names go to GitHub. Switch is excluded."
                    else if(coversOnly) "Switch titles go to TheGamesDB. Up to ${queue.size} searches. No screenshot requests."
                    else if(provider.name==DB) "Titles go to TheGamesDB. Up to ${2*queue.size+1} API calls. For Switch, choose Missing covers only to save calls."
                    else "Titles go to ${provider.name} and use your API allowance. Only matching titles are downloaded.")
                .setNegativeButton("Cancel",null).setPositiveButton("Download") { _,_ ->
                    downloadArt(queue,provider,custom?.text?.toString()?.trim(),coversOnly,refresh)
                }.show()
        }.show()
}
private fun Activity.downloadArt(queue:List<Entry>,provider:Provider,custom:String?,coversOnly:Boolean,refresh:()->Unit) {
    if(!scraping.compareAndSet(false,true)) return
    val stop=AtomicBoolean()
    val dialog=AlertDialog.Builder(this).setTitle("Downloading artwork").setMessage("Connecting…")
        .setNegativeButton("Stop") { _,_ -> stop.set(true) }.setOnCancelListener { stop.set(true) }.show()
    dialog.setCanceledOnTouchOutside(false)
    Thread {
        var count=0
        var checked=0
        var status="Finished"
        try {
            val dir=File(filesDir,"art")
            check(dir.isDirectory || dir.mkdirs())
            provider.checkAllowance()
            for(g in queue) {
                if(stop.get() || isDestroyed || isFinishing) break
                val message="${checked+1} / ${queue.size}    ·    $count images saved\n${g.title}"
                runOnUiThread { if(dialog.isShowing) dialog.setMessage(message) }
                val query=custom ?: g.lookupTitle
                if(g.system=="switch" && query.matches(Regex("(?i)0[0-9a-f]{15}"))) continue
                val links=provider.links(g,query,coversOnly)
                for((type,existing) in listOf("Boxarts" to g.cover?.takeUnless { it==g.icon },"Snaps" to g.shot,"Media" to g.label)) {
                    if(existing!=null || stop.get()) continue
                    val urls=if(provider.name==LR && type!="Media") artNames(g.file).map { name ->
                        "https://raw.githubusercontent.com/libretro-thumbnails/${artRepos.getValue(g.system)}/master/Named_$type/${Uri.encode(name)}.png"
                    } else listOfNotNull(links[type])
                    if(fetchArt(urls,File(dir,"${g.artId()}-$type.png"),stop)) count++
                }
                if(!stop.get()) checked++
            }
            if(stop.get()) status="Stopped"
        } catch(e:ProviderError) {
            status=e.reason
        } catch(_:Exception) {
            status="Interrupted. Check your connection or storage and try again."
        } finally {
            scraping.set(false)
            runOnUiThread {
                if(!isDestroyed && !isFinishing) {
                    dialog.dismiss()
                    if(count>0) refresh()
                    val allowance=provider.remaining?.let { "\nTheGamesDB calls remaining: $it" }.orEmpty()
                    val hint=if(count==0 && queue.any { it.system=="switch" }) "\nSelect a game, choose This game and enter its full title." else ""
                    AlertDialog.Builder(this).setTitle(status).setMessage("$checked games checked · $count images saved"+allowance+hint)
                        .setPositiveButton("OK",null).show()
                }
            }
        }
    }.start()
}
