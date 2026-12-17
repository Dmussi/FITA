package app.mussi.fita

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.util.LruCache
import java.util.concurrent.Executors

data class Entry(val system:String, val file:String, val uri:Uri, val path:String?, val label:Uri?, val cover:Uri?, val shot:Uri?) {
    val title = displayTitle(file)
}
private data class Node(val name:String, val id:String, val folder:Boolean)
private fun Uri.document(id:String) = Docs.buildDocumentUriUsingTree(this,id)

private fun Context.children(tree:Uri,id:String = Docs.getTreeDocumentId(tree)):List<Node> {
    val cols = arrayOf(Docs.Document.COLUMN_DISPLAY_NAME, Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_MIME_TYPE)
    return contentResolver.query(Docs.buildChildDocumentsUriUsingTree(tree,id),cols,null,null,null)?.use { cursor ->
        buildList {
            while(cursor.moveToNext()) add(Node(cursor.getString(0) ?: continue,cursor.getString(1),cursor.getString(2)==Docs.Document.MIME_TYPE_DIR))
        }
    } ?: error("Could not read the selected folder")
}
fun Context.scan(root:Uri, media:Uri?):List<Entry> {
    val art = media?.let { children(it).filter { f -> f.folder }.associateBy { f -> f.name.lowercase() } }.orEmpty()
    val games = mutableListOf<Entry>()
    for (dir in children(root).filter { it.folder }) {
        val sys = dir.name.lowercase()
        if (sys !in systems) continue
        val folders = art[sys]?.let { children(media!!,it.id).filter { f -> f.folder }.associateBy { f -> f.name } }.orEmpty()
        fun images(type:String):Map<String,Uri> {
            val id = folders[type]?.id ?: return emptyMap()
            return children(media!!,id).filter { !it.folder && it.name.substringAfterLast('.').lowercase() in setOf("jpg","jpeg","png","webp") }
                .associate { key(it.name) to media.document(it.id) }
        }
        val labels = images("physicalmedia")
        val covers = images("covers")
        val shots = images("screenshots")
        for (f in children(root,dir.id)) {
            if (f.folder || !accepts(sys,f.name)) continue
            val k = key(f.name)
            val path = if(root.authority=="com.android.externalstorage.documents") storagePath(f.id) else null
            games.add(Entry(sys,f.name,root.document(f.id),path,labels[k],covers[k],shots[k]))
        }
    }
    return games.sortedWith(compareBy({it.system},{it.title.lowercase()}))
}

object Pictures {
    private val pool = Executors.newFixedThreadPool(2)
    private val cache = object:LruCache<Uri,Bitmap>(24*1024*1024) {
        override fun sizeOf(key:Uri,value:Bitmap) = value.allocationByteCount
    }
    private val pending = mutableMapOf<Uri,MutableList<android.view.View>>()
    private val failed = mutableSetOf<Uri>()
    fun get(view:android.view.View,uri:Uri?):Bitmap? {
        if(uri==null || uri in failed) return null
        cache.get(uri)?.let { return it }
        pending[uri]?.let { if(view !in it) it.add(view); return null }
        pending[uri] = mutableListOf(view)
        val resolver = view.context.contentResolver
        pool.execute {
            val bmp = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { d,info,_ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val edge = maxOf(info.size.width,info.size.height)
                    d.setTargetSampleSize(maxOf(1,(edge+767)/768))
                }
            }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if(bmp!=null) cache.put(uri,bmp) else failed.add(uri)
                pending.remove(uri)?.forEach { it.invalidate() }
            }
        }
        return null
    }
}
