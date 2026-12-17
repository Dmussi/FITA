package app.mussi.fita

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.File
import org.json.JSONObject

private const val feed="https://raw.githubusercontent.com/Dmussi/d-slot/community/gotx.json"
private const val about="https://retrohandhelds.gg/gotx-what-is-it/"
private const val invite="https://discord.gg/retrohandhelds"

fun ShelfActivity.community(force:Boolean=false) {
    val cache=File(filesDir,"gotx.json")
    val loading=AlertDialog.Builder(this).setTitle("Community").setMessage("Reading Retro Handhelds picks…").show()
    Thread {
        fun parse(data:String)=JSONObject(data).also { require(it.getJSONArray("picks").length()>0) }
        var offline=false
        var json=runCatching { parse(cache.readText()) }.getOrNull()
        if(force || json==null || System.currentTimeMillis()-cache.lastModified()>10800000L) {
            runCatching {
                val data=AppStore.fetch(feed,512*1024)
                json=parse(data)
                val temp=File(filesDir,"gotx.tmp")
                temp.writeText(data)
                temp.renameTo(cache)
            }.onFailure { offline=true }
        }
        val result=json
        runOnUiThread {
            if(isDestroyed || isFinishing || !loading.isShowing) return@runOnUiThread
            loading.dismiss()
            val month=result?.optString("month").orEmpty()
            val header=if(result==null) "Picks unavailable. Check your connection."
                else (if(offline) "Saved picks · " else "")+month+"   "+result.optString("headline")
            val dialog=StoreDialog(this,"COMMUNITY   /   Retro Handhelds",header)
            val picks=result?.optJSONArray("picks")
            val games=shelf.items
            for(i in 0 until (picks?.length() ?: 0)) {
                val pick=picks?.optJSONObject(i) ?: continue
                val name=pick.optString("title").takeIf { it.isNotBlank() } ?: continue
                val systemsList=pick.optJSONArray("consoles")
                val platforms=(0 until (systemsList?.length() ?: 0)).map { systemsList!!.optString(it) }
                val target=matchKey(name)
                val matches=games.filter { matchKey(searchTitle(it.file))==target }
                val heading=listOf(pick.optString("kind"),pick.optString("label"),name).filter { it.isNotBlank() }.joinToString("   ·   ")
                dialog.addRow(heading+"\n"+platforms.joinToString(" / ")+if(matches.isEmpty()) "    ·    Not in library" else "    ·    View on shelf") {
                    fun go(g:Entry) {
                        val pos=shelf.items.indexOfFirst { it.id==g.id }
                        if(pos>=0) { dialog.dismiss(); shelf.showTab(2); shelf.select(pos) }
                    }
                    if(matches.size==1) go(matches.first())
                    else if(matches.isNotEmpty()) AlertDialog.Builder(this).setTitle(name)
                        .setItems(matches.map { it.system.uppercase()+"   "+it.title }.toTypedArray()) { _,j -> go(matches[j]) }.show()
                    else Toast.makeText(this,"No matching title in your library",Toast.LENGTH_SHORT).show()
                }
            }
            fun open(link:String) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link))) }
                    .onFailure { dialog.setError("No browser available") }
            }
            dialog.addButton("Monthly post") { open(result?.optString("article")?.takeIf { it.startsWith("https://retrohandhelds.gg/") } ?: about) }
            dialog.addButton("Discord") { open(invite) }
            dialog.addButton("Refresh") { dialog.dismiss(); community(true) }
            dialog.addButton("Back") { dialog.dismiss() }
            dialog.show()
            dialog.focusFirst()
        }
    }.start()
}
