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
private fun Activity.account(name:String,edit:Boolean,ready:(Provider)->Unit) {
    val prefs=getSharedPreferences("providers",0)
    val saved=runCatching {
        val bytes=Base64.decode(prefs.getString(name,null) ?: return@runCatching null,Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,keyForArt(),GCMParameterSpec(128,bytes,0,12))
        val data=JSONArray(String(cipher.doFinal(bytes,12,bytes.size-12)))
        List(data.length()) { data.getString(it) }
    }.getOrNull()
    if(!edit && saved!=null) return ready(Provider(name,saved))
    val labels=if(name==SS) listOf("Developer ID","Developer password","Registered software name","User ID (optional)","User password (optional)") else listOf("TheGamesDB API key")
    val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(36,12,36,12) }
    val fields=labels.mapIndexed { i,label ->
        EditText(this).apply {
            hint=label
            setSingleLine()
            inputType=InputType.TYPE_CLASS_TEXT or (if(name==DB || i==1 || i==4) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
            setText(saved?.getOrNull(i) ?: if(i==2) "FITA" else "")
            body.addView(this)
        }
    }
    val dialog=AlertDialog.Builder(this).setTitle(name).setView(ScrollView(this).apply { addView(body) })
        .setPositiveButton("Save",null).setNegativeButton("Cancel",null)
        .setNeutralButton("Forget") { _,_ -> prefs.edit().remove(name).apply() }.create()
    dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    dialog.show()
    dialog.getButton(-1).setOnClickListener {
        val values=fields.map { it.text.toString().trim() }
        if(values.take(if(name==DB) 1 else 3).any { it.isBlank() } || (name==SS && values[3].isBlank()!=values[4].isBlank())) {
            Toast.makeText(this,"Fill required fields and both or neither user fields",Toast.LENGTH_LONG).show()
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
        if(!edit) ready(Provider(name,values))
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
