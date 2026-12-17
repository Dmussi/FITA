@file:Suppress("DEPRECATION")
package app.mussi.fita

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal class Updates(private val host:Activity) {
    private val pm=host.packageManager
    private val pkg=host.packageName
    private val installed=pm.getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES)
    val version=installed.versionName.orEmpty()
    private val prefs=host.getSharedPreferences("updates",0)
    private val worker=Executors.newSingleThreadExecutor()
    private var busy=false
    private var active=false
    private var deferred:(()->Unit)?=null
    private var waiting:File?=null
    private val api="https://api.github.com/repos/Dmussi/FITA/releases/latest"
    private val releases="https://github.com/Dmussi/FITA/releases/download/"
    private val apk=File(host.cacheDir,"updates/FITA.apk")

    fun pause() { active=false }
    fun close() { worker.shutdownNow(); deferred=null }
    fun resume() {
        active=true
        waiting?.let {
            waiting=null
            if(pm.canRequestPackageInstalls()) install(it) else note("Allow FITA to install updates, then try again.")
            return
        }
        deferred?.let { deferred=null; it(); return }
        if(System.currentTimeMillis()-prefs.getLong("checked",0)>86_400_000) check(false)
    }
    private fun note(message:String) = Toast.makeText(host,message,Toast.LENGTH_LONG).show()
    private fun <T> run(manual:Boolean,task:()->T,finish:(T)->Unit) {
        if(busy) { if(manual) note("Update already in progress"); return }
        busy=true
        worker.execute {
            val result=runCatching(task)
            host.runOnUiThread {
                if(host.isFinishing || host.isDestroyed) return@runOnUiThread
                busy=false
                val action:()->Unit = {
                    result.fold(finish) { if(manual) note("Update failed. Check your connection or try again later.") }
                }
                if(active) action() else deferred=action
            }
        }
    }
    private fun <T> read(url:String,block:(java.io.InputStream)->T):T {
        val c=URL(url).openConnection() as HttpsURLConnection
        c.connectTimeout=10000
        c.readTimeout=30000
        c.setRequestProperty("User-Agent","FITA-Android/"+version)
        try {
            require(c.responseCode==200 && c.url.protocol=="https")
            return c.inputStream.buffered().use(block)
        } finally { c.disconnect() }
    }
    fun check(manual:Boolean) {
        if(pkg.endsWith(".debug")) { if(manual) note("Updates require the release version of FITA"); return }
        if(manual && !busy) note("Checking for updates…")
        run(manual,{
            val json=read(api) { JSONObject(it.bufferedReader().readText()) }
            val tag=json.getString("tag_name")
            if(!isUpgrade(version,tag)) null else {
                val assets=json.getJSONArray("assets")
                val asset=(0 until assets.length()).map { assets.getJSONObject(it) }.first { it.getString("name")=="FITA.apk" }
                val link=releases+tag+"/FITA.apk"
                require(asset.getString("browser_download_url")==link)
                Triple(tag,link,asset.getString("digest"))
            }
        }) { update ->
            prefs.edit().putLong("checked",System.currentTimeMillis()).apply()
            if(update==null) {
                if(manual) note("FITA v$version is up to date")
            } else AlertDialog.Builder(host).setTitle("FITA "+update.first+" is available")
                .setMessage("Download the signed update and open Android’s installer? Your library settings will stay in place.")
                .setNegativeButton("Later",null)
                .setPositiveButton("Download") { _,_-> download(update) }.show()
        }
    }
    private fun download(update:Triple<String,String,String>) {
        note("Downloading FITA "+update.first)
        run(true,{
            apk.parentFile!!.mkdirs()
            val digest=MessageDigest.getInstance("SHA-256")
            read(update.second) { input ->
                apk.outputStream().use { out ->
                    val buf=ByteArray(32768)
                    var total=0
                    while(true) {
                        val n=input.read(buf)
                        if(n<0) break
                        total+=n
                        require(total<=100_000_000 && !Thread.currentThread().isInterrupted)
                        digest.update(buf,0,n)
                        out.write(buf,0,n)
                    }
                }
            }
            require("sha256:"+digest.digest().joinToString("") { "%02x".format(it) }==update.third)
            val next=requireNotNull(pm.getPackageArchiveInfo(apk.path,PackageManager.GET_SIGNING_CERTIFICATES))
            require(next.packageName==pkg && next.longVersionCode>installed.longVersionCode)
            require("v"+next.versionName==update.first)
            val currentSigner=requireNotNull(installed.signingInfo).apkContentsSigners.single()
            require(requireNotNull(next.signingInfo).apkContentsSigners.single()==currentSigner)
            apk
        }) { file ->
            if(pm.canRequestPackageInstalls()) install(file)
            else AlertDialog.Builder(host).setTitle("Allow updates from FITA")
                .setMessage("Turn on Allow from this source for FITA, then return to confirm the update.")
                .setNegativeButton("Cancel",null).setPositiveButton("Settings") { _,_->
                    waiting=file
                    runCatching { host.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$pkg"))) }
                        .onFailure { waiting=null; note("Open Android settings and allow FITA to install apps.") }
                }.show()
        }
    }
    private fun install(file:File) {
        runCatching {
            val uri=FileProvider.getUriForFile(host,"$pkg.updates",file)
            host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { note("Android could not open the installer.") }
    }
}
