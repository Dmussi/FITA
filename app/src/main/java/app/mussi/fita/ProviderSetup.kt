package app.mussi.fita

import android.app.Activity
import android.app.AlertDialog
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.widget.*
import android.util.Base64
import android.text.InputType
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray

private fun keyForArt():SecretKey {
    val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return store.getKey("fita.media",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder("fita.media",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        generateKey()
    }
}
private fun Activity.builtIn(name:String):List<String> {
    val values=if(name==SS) listOf(getString(R.string.screenscraper_dev_id),getString(R.string.screenscraper_dev_password),getString(R.string.screenscraper_softname))
        else listOf(getString(R.string.thegamesdb_api_key))
    if(values.any { it.isBlank() }) return emptyList()
    return values.map { String(Base64.decode(it,Base64.NO_WRAP)) }
}
private fun Activity.account(name:String,edit:Boolean,ready:(Provider)->Unit) {
    val bundled=builtIn(name)
    if(name==DB && bundled.isNotEmpty()) {
        if(!edit) ready(Provider(DB,bundled))
        else Toast.makeText(this,"TheGamesDB is included with FITA",Toast.LENGTH_SHORT).show()
        return
    }
    val prefs=getSharedPreferences("providers",0)
    val saved=runCatching {
        val bytes=Base64.decode(prefs.getString(name,null) ?: return@runCatching null,Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,keyForArt(),GCMParameterSpec(128,bytes,0,12))
        val data=JSONArray(String(cipher.doFinal(bytes,12,bytes.size-12)))
        List(data.length()) { data.getString(it) }
    }.getOrNull()
    val personal=name==SS && bundled.isNotEmpty()
    val previous=if(personal) saved?.takeLast(2)?.takeIf { it.size==2 && it.none(String::isBlank) }
        else saved?.takeIf { it.size==if(name==SS) 5 else 1 }
    if(!edit && previous!=null) return ready(Provider(name,bundled+previous))
    if(!edit && bundled.isEmpty()) {
        AlertDialog.Builder(this).setTitle(name)
            .setMessage("This release has no shared $name access. You can use Libretro without a key or configure your own developer access in Manage credentials.")
            .setPositiveButton("Use Libretro") { _,_ -> ready(Provider(LR,emptyList())) }
            .setNegativeButton("Cancel",null).show()
        return
    }
    val labels=if(personal) listOf("ScreenScraper username","ScreenScraper password")
        else if(name==SS) listOf("Developer ID","Developer password","Registered software name","User ID (optional)","User password (optional)") else listOf("TheGamesDB API key")
    val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(36,12,36,12) }
    val fields=labels.mapIndexed { i,label ->
        EditText(this).apply {
            hint=label
            setSingleLine()
            inputType=InputType.TYPE_CLASS_TEXT or (if(name==DB || i==1 || i==4) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
            setText(previous?.getOrNull(i) ?: if(i==2) "FITA" else "")
            body.addView(this)
        }
    }
    val dialog=AlertDialog.Builder(this).setTitle(if(personal) "Your ScreenScraper account" else name).setView(ScrollView(this).apply { addView(body) })
        .setPositiveButton("Save",null).setNegativeButton("Cancel",null)
        .setNeutralButton("Forget") { _,_ -> prefs.edit().remove(name).apply() }.create()
    dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    dialog.show()
    dialog.getButton(-1).setOnClickListener {
        val values=fields.map { it.text.toString().trim() }
        if(values.take(3).any { it.isBlank() } || (values.size==5 && values[3].isBlank()!=values[4].isBlank())) {
            Toast.makeText(this,if(personal) "Enter your username and password" else "Check required fields",Toast.LENGTH_LONG).show()
            return@setOnClickListener
        }
        runCatching {
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,keyForArt())
            val data=cipher.iv+cipher.doFinal(JSONArray(values).toString().toByteArray())
            prefs.edit().putString(name,Base64.encodeToString(data,Base64.NO_WRAP)).apply()
        }.onFailure {
            Toast.makeText(this,"Could not encrypt credentials",Toast.LENGTH_LONG).show()
            return@setOnClickListener
        }
        dialog.dismiss()
        if(!edit) ready(Provider(name,bundled+values))
    }
}

fun Activity.scrapeMenu(games:List<Entry>,selected:Entry?,refresh:()->Unit) {
    fun start(provider:Provider)=scrapeScope(games,selected,provider,refresh)
    AlertDialog.Builder(this).setTitle("Artwork source")
        .setItems(arrayOf("Libretro · No key",SS,DB,"Manage credentials")) { _,i ->
            when(i) {
                0 -> start(Provider(LR,emptyList()))
                1,2 -> account(if(i==1) SS else DB,false,::start)
                else -> AlertDialog.Builder(this).setTitle("Manage credentials").setItems(arrayOf(SS,DB)) { _,j ->
                    account(if(j==0) SS else DB,true,::start)
                }.show()
            }
        }.show()
}
